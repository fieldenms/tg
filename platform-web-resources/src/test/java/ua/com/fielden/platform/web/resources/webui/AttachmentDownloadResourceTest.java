package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Inject;
import com.google.inject.name.Named;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Disposition;
import org.restlet.data.Method;
import org.restlet.data.Status;
import org.restlet.representation.Representation;
import ua.com.fielden.platform.attachment.Attachment;
import ua.com.fielden.platform.attachment.AttachmentUploader;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.attachment.AttachmentDownload_CanExecute_Token;
import ua.com.fielden.platform.security.user.*;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.assertEquals;
import static ua.com.fielden.platform.web.resources.webui.AttachmentDownloadResource.*;

/// Tests for the response of [AttachmentDownloadResource], and for its authorisation.
///
public class AttachmentDownloadResourceTest extends AbstractWebResourceWithDaoTestCase {

    private static final String
            USER_WITH_ALL_TOKENS_BUT_DOWNLOAD = "USER_1",
            USER_WITH_ONLY_DOWNLOAD_TOKEN = "USER_2";

    @Inject private RestServerUtil restUtil;
    @Inject private IDeviceProvider deviceProvider;
    @Inject private IDates dates;
    @Inject private IUserProvider userProvider;
    @Inject private ISecurityTokenProvider securityTokenProvider;
    @Inject @Named("attachments.location") private String attachmentsLocation;

    private final List<Path> uploadedFiles = new ArrayList<>();

    @Before
    public void createAttachmentsLocation() throws IOException {
        Files.createDirectories(Path.of(attachmentsLocation));
    }

    @After
    public void deleteUploadedFiles() throws IOException {
        for (final Path file : uploadedFiles) {
            Files.deleteIfExists(file);
        }
    }

    @Test
    public void PDF_served_inline_restricts_the_content_with_nosniff_and_a_content_security_policy() {
        final var attachment = upload("document.pdf", "%PDF-1.4\n%%EOF\n");

        final var response = new Response(downloadRequest(attachment, true));
        final Representation file = download(response);
        assertEquals(Disposition.TYPE_INLINE, file.getDisposition().getType());
        assertEquals(X_CONTENT_TYPE_OPTIONS, response.getHeaders().getFirstValue(HEADER_X_CONTENT_TYPE_OPTIONS));
        assertEquals(CONTENT_SECURITY_POLICY, response.getHeaders().getFirstValue(HEADER_CONTENT_SECURITY_POLICY));
    }

    @Test
    public void file_served_as_attachment_restricts_the_content_with_nosniff_and_a_content_security_policy() {
        final var attachment = upload("notes.txt", "Notes.");

        final var response = new Response(downloadRequest(attachment, false));
        final Representation file = download(response);
        assertEquals(Disposition.TYPE_ATTACHMENT, file.getDisposition().getType());
        assertEquals(X_CONTENT_TYPE_OPTIONS, response.getHeaders().getFirstValue(HEADER_X_CONTENT_TYPE_OPTIONS));
        assertEquals(CONTENT_SECURITY_POLICY, response.getHeaders().getFirstValue(HEADER_CONTENT_SECURITY_POLICY));
    }

    @Test
    public void file_is_downloaded_and_previewed_only_by_a_user_with_the_download_token() throws IOException {
        final var content = "%PDF-1.4\n%%EOF\n";
        final var attachment = upload("document.pdf", content);

        for (final var inline : List.of(false, true)) {
            final var refusal = new Response(downloadRequest(attachment, inline));
            final Representation error = downloadAs(USER_WITH_ALL_TOKENS_BUT_DOWNLOAD, refusal);
            assertEquals(Status.SERVER_ERROR_INTERNAL, refusal.getStatus());
            // The representation of an error is gzip-encoded.
            assertThat(new String(new GZIPInputStream(error.getStream()).readAllBytes(), UTF_8))
                    .contains("Permission denied due to token [%s] restriction.".formatted(AttachmentDownload_CanExecute_Token.TITLE));

            final var response = new Response(downloadRequest(attachment, inline));
            final Representation file = downloadAs(USER_WITH_ONLY_DOWNLOAD_TOKEN, response);
            assertEquals(Status.SUCCESS_OK, response.getStatus());
            assertEquals(content, file.getText());
        }
    }

    @Override
    public boolean saveDataPopulationScriptToFile() {
        return false;
    }

    @Override
    public boolean useSavedDataPopulationScript() {
        return false;
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        createUser(USER_WITH_ALL_TOKENS_BUT_DOWNLOAD, "ROLE_1", token -> token != AttachmentDownload_CanExecute_Token.class);
        createUser(USER_WITH_ONLY_DOWNLOAD_TOKEN, "ROLE_2", token -> token == AttachmentDownload_CanExecute_Token.class);
    }

    /// Creates a user with a role that has access to `tokens`.
    ///
    private void createUser(final String username, final String roleName, final Predicate<Class<? extends ISecurityToken>> tokens) {
        final var role = save(new_(UserRole.class, roleName, "Role").setActive(true));
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.addAssociations(securityTokenProvider.allSecurityTokens().stream()
                                               .filter(tokens)
                                               .map(token -> co$Association.new_().setRole(role).setSecurityToken(token))
                                               .toList());
        final var user = save(new_(User.class, username).setBase(true).setEmail(username + "@unit-test.software").setActive(true));
        save(new_composite(UserAndRoleAssociation.class, user, role));
    }

    /// Downloads a file as the specified user, and returns to the current one.
    ///
    private Representation downloadAs(final String username, final Response response) {
        final var currentUser = userProvider.getUser();
        final IUser coUser = co(User.class);
        userProvider.setUser(coUser.findUser(username));
        try {
            return download(response);
        } finally {
            userProvider.setUser(currentUser);
        }
    }

    private Attachment upload(final String fileName, final String content) {
        final var uploader = new_(AttachmentUploader.class);
        uploader.setOrigFileName(fileName).setLastModified(dates.now().toDate()).setInputStream(new ByteArrayInputStream(content.getBytes(UTF_8)));
        final Attachment attachment = co$(AttachmentUploader.class).save(uploader).getKey();
        uploadedFiles.add(Path.of(attachmentsLocation, attachment.getSha1()));
        return attachment;
    }

    private static Request downloadRequest(final Attachment attachment, final boolean inline) {
        final var request = new Request(Method.GET, "http://localhost/download_attachment/%s/%s%s".formatted(attachment.getId(), attachment.getSha1(), inline ? "?inline=true" : ""));
        request.getAttributes().put("attachment-id", attachment.getId().toString());
        request.getAttributes().put("attachment-sha1", attachment.getSha1());
        return request;
    }

    private Representation download(final Response response) {
        return new AttachmentDownloadResource(restUtil, co(Attachment.class), deviceProvider, dates, new Context(), response.getRequest(), response).download();
    }

}
