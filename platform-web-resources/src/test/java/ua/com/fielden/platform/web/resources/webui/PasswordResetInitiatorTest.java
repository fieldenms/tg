package ua.com.fielden.platform.web.resources.webui;

import jakarta.mail.internet.MimeMessage;
import org.junit.Test;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.PasswordResetUuid;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserSecret;
import ua.com.fielden.platform.security.user.UserSecretCo;
import ua.com.fielden.platform.test.ioc.UniversalConstantsForTesting;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.entity.AbstractPersistentEntity.LAST_UPDATED_BY;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.fetchKeyAndDescOnly;

/// Tests for password resets performed by [PasswordResetInitiator] on behalf of requests, which have no current user.
///
public class PasswordResetInitiatorTest extends AbstractWebResourceWithDaoTestCase {

    private static final String APP_URI = "https://tgdev.com/";

    private final IUserProvider up = getInstance(IUserProvider.class);
    private final IUniversalConstants constants = getInstance(IUniversalConstants.class);

    @Test
    public void reset_is_performed_asynchronously_and_sends_a_valid_link_with_SU_as_the_current_user() {
        // The executor queues the reset, which is performed explicitly below.
        final List<Runnable> queue = new ArrayList<>();
        final List<PasswordResetUuid> sent = new ArrayList<>();
        final var initiator = newInitiator(sent::add, queue);

        final User currUser = up.getUser();
        up.clearUser();
        try {
            initiator.initiate("USER1");
            assertEquals(1, queue.size());
            assertNull("The link should not be assigned by the requesting thread.", secretOf("USER1").getResetUuid());
            assertTrue("The link should not be sent by the requesting thread.", sent.isEmpty());

            queue.getFirst().run();
            assertNull("The current user should be cleared after the reset.", up.getUser());
        } finally {
            up.setUser(currUser);
        }

        assertEquals(1, sent.size());
        assertEquals("USER1", sent.getFirst().secret().getKey().getKey());
        assertTrue(co$User().isPasswordResetUuidValid(sent.getFirst().value(), constants.serverNow().toDate()));
        assertEquals(User.system_users.SU.name(), secretOf("USER1").getLastUpdatedBy().getKey());
    }

    @Test
    public void each_user_with_the_same_email_address_is_sent_a_valid_link_of_their_own_unless_in_cooldown() {
        for (final String username : List.of("BASE1", "BASE2", "BASE3")) {
            co$User().save(new_(User.class, username).setBase(true).setEmail("base@company.com").setActive(true));
        }
        final List<Runnable> queue = new ArrayList<>();
        final List<PasswordResetUuid> sent = new ArrayList<>();
        final var initiator = newInitiator(sent::add, queue);

        initiateAndPerform(initiator, queue, "BASE2");
        assertThat(sent).extracting(resetUuid -> resetUuid.secret().getKey().getKey()).containsExactly("BASE2");

        initiateAndPerform(initiator, queue, "base@company.com");
        assertThat(sent).extracting(resetUuid -> resetUuid.secret().getKey().getKey()).containsExactly("BASE2", "BASE1", "BASE3");
        assertThat(sent).allSatisfy(resetUuid -> {
            assertThat(resetUuid.secret().getKey().getEmail()).isEqualTo("base@company.com");
            assertThat(co$User().findUserByResetUuid(resetUuid.value())).contains(resetUuid.secret().getKey());
        });

        initiateAndPerform(initiator, queue, "base@company.com");
        assertThat(sent).as("No more links should be sent within the cooldown.").hasSize(3);
    }

    @Test
    public void nothing_is_performed_for_an_unknown_user_and_a_user_in_cooldown() {
        final List<Runnable> queue = new ArrayList<>();
        final var initiator = newInitiator(_ -> {}, queue);

        initiator.initiate("UNKNOWN");
        assertEquals(0, queue.size());
        initiator.initiate("USER1");
        assertEquals(1, queue.size());
        initiator.initiate("USER1");
        assertEquals("A reset for a user in cooldown should not be performed.", 1, queue.size());
    }

    @Test
    public void nothing_is_performed_for_a_user_without_an_email_address() {
        // An active user is required to have an email address, but it could be missing in legacy data.
        final User user = new_(User.class, "USER3").setBase(true).setActive(true);
        user.getProperty(User.EMAIL).setRequired(false);
        final User savedUser = co$User().save(user);
        assertTrue(savedUser.isActive());
        assertNull(savedUser.getEmail());

        final List<Runnable> queue = new ArrayList<>();
        newInitiator(_ -> {}, queue).initiate("USER3");
        assertEquals(0, queue.size());
    }

    @Test
    public void failure_to_send_a_link_is_not_reported_to_the_caller_and_ends_the_cooldown_only_of_that_user() {
        final List<String> attempts = new ArrayList<>();
        final List<Runnable> queue = new ArrayList<>();
        final var initiator = newInitiator(
                resetUuid -> {
                    final String username = resetUuid.secret().getKey().getKey();
                    attempts.add(username);
                    // Only the first attempt for USER1 fails.
                    if (attempts.equals(List.of("USER2", "USER1"))) {
                        throw new IllegalStateException("The mail server is not available.");
                    }
                },
                queue);

        initiateAndPerform(initiator, queue, "USER2");
        initiateAndPerform(initiator, queue, "USER1");
        assertEquals(List.of("USER2", "USER1"), attempts);

        initiateAndPerform(initiator, queue, "USER1");
        assertEquals("Another link should be sent at once after a failure.", List.of("USER2", "USER1", "USER1"), attempts);

        initiateAndPerform(initiator, queue, "USER1");
        initiateAndPerform(initiator, queue, "USER2");
        assertEquals("No more links should be sent within the cooldown.", List.of("USER2", "USER1", "USER1"), attempts);
    }

    @Test
    public void valid_link_is_emailed_to_the_user_on_another_thread() throws Exception {
        try (final var smtpServer = new SmtpServer()) {
            newInitiatorWithMailServer(smtpServer.address()).initiate("user1@company.com");

            final MimeMessage email = smtpServer.receivedEmail();
            assertEquals("USER1@company.com", email.getAllRecipients()[0].toString());
            assertEquals("[TG Test] Password reset request", email.getSubject());
            final var matcher = Pattern.compile("\\Q%sreset_password/\\E(\\S++)".formatted(APP_URI)).matcher((String) email.getContent());
            assertTrue("There should be a link in the email.", matcher.find());
            assertTrue(co$User().isPasswordResetUuidValid(matcher.group(1), constants.serverNow().toDate()));
        }
    }

    /// Resets the password of the user identified by `usernameOrEmail` with `cooldown`, and returns the UUID of the link sent to the user, if any.
    ///
    static Optional<PasswordResetUuid> resetPassword(final AbstractWebResourceWithDaoTestCase testCase, final PasswordResetCooldown cooldown, final String usernameOrEmail) {
        final IUserProvider up = testCase.getInstance(IUserProvider.class);
        final List<Runnable> queue = new ArrayList<>();
        final List<PasswordResetUuid> sent = new ArrayList<>();
        final var initiator = new PasswordResetInitiator(
                testCase.getInstance(ICompanionObjectFinder.class), up, testCase.getInstance(IUniversalConstants.class), cooldown, sent::add, queue::add);
        initiator.initiate(usernameOrEmail);
        performAll(queue, up);
        assertThat(sent).as("A reset should send a link, unless it fails.").hasSameSizeAs(queue);
        return sent.stream().findFirst();
    }

    /// Performs the queued resets on the current thread, and restores the current user, which each reset clears.
    ///
    private static void performAll(final List<Runnable> queue, final IUserProvider up) {
        final User currUser = up.getUser();
        try {
            queue.forEach(Runnable::run);
        } finally {
            up.setUser(currUser);
        }
    }

    private void initiateAndPerform(final PasswordResetInitiator initiator, final List<Runnable> queue, final String username) {
        initiator.initiate(username);
        performAll(queue, up);
        queue.clear();
    }

    private PasswordResetInitiator newInitiator(final Consumer<PasswordResetUuid> emailSender, final List<Runnable> queue) {
        return new PasswordResetInitiator(getInstance(ICompanionObjectFinder.class), up, constants, new PasswordResetCooldown(), emailSender, queue::add);
    }

    /// Creates an initiator as applications do, except for the address of the mail server.
    ///
    private PasswordResetInitiator newInitiatorWithMailServer(final String address) {
        final var constants = new UniversalConstantsForTesting("TG Test", address, "platform@company.com", getInstance(IDates.class));
        return new PasswordResetInitiator(getInstance(ICompanionObjectFinder.class), up, constants, new PasswordResetCooldown(), APP_URI);
    }

    private UserSecret secretOf(final String username) {
        final UserSecretCo coUserSecret = co(UserSecret.class);
        return coUserSecret.findByIdOptional(co$User().findUser(username).getId(), coUserSecret.getFetchProvider().with(LAST_UPDATED_BY).fetchModel()).orElseThrow();
    }

    private IUser co$User() {
        return co$(User.class);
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

        final IUser coUser = co$User();
        coUser.save(new_(User.class, User.system_users.SU.name()).setBase(true).setEmail("SU@company.com").setActive(true));
        coUser.save(new_(User.class, "USER1").setBase(true).setEmail("USER1@company.com").setActive(true));
        coUser.save(new_(User.class, "USER2").setBase(true).setEmail("USER2@company.com").setActive(true));

        // Saving a new user assigns a reset UUID for the initial password, which these users are assumed to have used.
        final UserSecretCo coUserSecret = co$(UserSecret.class);
        for (final String username : List.of("USER1", "USER2")) {
            coUserSecret.save(coUserSecret.findByUsername(username).orElseThrow().setResetUuid(null));
        }
    }

    /// A mail server that receives one email.
    ///
    private static final class SmtpServer implements AutoCloseable {
        private final ServerSocket serverSocket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        private final CompletableFuture<MimeMessage> email = new CompletableFuture<>();

        SmtpServer() throws IOException {
            Thread.ofVirtual().start(() -> {
                try {
                    email.complete(receive());
                } catch (final Exception ex) {
                    email.completeExceptionally(ex);
                }
            });
        }

        String address() {
            return "%s:%s".formatted(serverSocket.getInetAddress().getHostAddress(), serverSocket.getLocalPort());
        }

        MimeMessage receivedEmail() throws Exception {
            return email.get(30, SECONDS);
        }

        private MimeMessage receive() throws Exception {
            try (final var socket = serverSocket.accept();
                 final var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), ISO_8859_1));
                 final var out = new PrintStream(socket.getOutputStream(), true, ISO_8859_1))
            {
                out.print("220 ready\r\n");
                MimeMessage message = null;
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    if (line.equals("DATA")) {
                        out.print("354 send the message\r\n");
                        final var content = new StringBuilder();
                        for (line = in.readLine(); !line.equals("."); line = in.readLine()) {
                            content.append(line).append("\r\n");
                        }
                        message = new MimeMessage(null, new ByteArrayInputStream(content.toString().getBytes(ISO_8859_1)));
                    }
                    out.print(line.equals("QUIT") ? "221 bye\r\n" : "250 ok\r\n");
                }
                return message;
            }
        }

        @Override
        public void close() throws IOException {
            serverSocket.close();
        }
    }

}
