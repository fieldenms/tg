package ua.com.fielden.platform.attachment;

import com.google.inject.Inject;
import com.google.inject.name.Named;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.compressors.gzip.GzipUtils;
import org.apache.logging.log4j.Logger;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.mime.MediaType;
import org.apache.tika.parser.AutoDetectParser;
import ua.com.fielden.platform.attachment.IMalwareScanner.ScanResult.Found;
import ua.com.fielden.platform.attachment.IMalwareScanner.ScanResult.Ok;
import ua.com.fielden.platform.attachment.IMalwareScanner.ScanResult.ScannerError;
import ua.com.fielden.platform.attachment.IMalwareScanner.ScanResult.ScannerNotAvailable;
import ua.com.fielden.platform.cypher.HexString;
import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.dao.exceptions.EntityAlreadyExists;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.rx.AbstractSubjectKind;
import ua.com.fielden.platform.security.user.User;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toUnmodifiableSet;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.attachment.FileTypes.OTHER;
import static ua.com.fielden.platform.attachment.FileTypes.TAR;
import static ua.com.fielden.platform.error.Result.*;

/// DAO implementation for companion object [AttachmentUploaderCo].
///
/// It has two responsibilities:
///
/// - Save the input stream as a file into the attachment location, but only if another file with the same content does not yet exist.
///   This happens outside a DB transaction.
/// - Create and persist an attachment [Attachment] associated with the uploaded file resource.
///   This happens in a DB transaction.
///
@EntityType(AttachmentUploader.class)
public class AttachmentUploaderDao extends CommonEntityDao<AttachmentUploader> implements AttachmentUploaderCo {

    private static final Logger LOGGER = getLogger(AttachmentUploaderDao.class);
    /// A single parser shared by all uploads.
    /// Its construction is expensive, as it discovers and instantiates all available parsers and detectors, while the constructed instance is thread-safe.
    private static final AutoDetectParser PARSER = new AutoDetectParser();
    private static final Random RND = new Random(100);
    private static final int DEBUG_DELAY_PROCESSING_TIME_MILLIS = 0;

    public static final String WARN_RESTRICTED_MIME = "An attempt to load file [%s] with a restricted mime type [%s] by user [%s].";
    public static final String WARN_RESTRICTED_MIME_IN_ARCHIVE = "An attempt to load archive [%s] with entry [%s] of a restricted mime type [%s] by user [%s].";
    public static final String WARN_ARCHIVE_IN_ARCHIVE = "An attempt to load archive [%s] with another archive [%s] by user [%s].";
    public static final String ERR_RESTRICTED_MIME = "Files of type [%s] are not supported.";
    public static final String ERR_RESTRICTED_MIME_IN_ARCHIVE = "Archives with files of type [%s] are not supported.";
    public static final String ERR_MISSING_INPUT_STREAM = "Input stream was not provided.";
    public static final String ERR_ATTACHMENT_NOT_FOUND = "Attachment [%s] could not be located.";
    public static final String ERR_ENCRYPTED_ZIP = "Encrypted ZIP files are not supported.";
    public static final String ERR_ARCHIVE_IN_ARCHIVE = "Archives with other archives are not supported.";
    public static final String ERR_UNREADABLE_ARCHIVE = "The archive could not be read, and its files could not be checked.";
    public static final String ERR_INFECTION_FOUND = "Infection found. This incident will be reported.";
    public static final String ERR_MALWARE_SCANNING = "An error was encountered during malware scanning.";

    /// The first bytes of the files that macOS adds to archives: `._*`, which are in the AppleDouble format, and `.DS_Store`.
    private static final byte[]
            APPLE_DOUBLE_SIGNATURE = {0x00, 0x05, 0x16, 0x07},
            DS_STORE_SIGNATURE = {0x00, 0x00, 0x00, 0x01, 'B', 'u', 'd', '1'};

    public final String attachmentsLocation;
    public final Set<String> attachmentsAllowlist;

    private final IMalwareScanner malwareScanner;

    @Inject
    public AttachmentUploaderDao(
            final @Named("attachments.location") String attachmentsLocation,
            final @Named("attachments.allowlist") String attachmentsAllowlist,
            final IMalwareScanner malwareScanner)
    {
        this.attachmentsLocation = attachmentsLocation;
        this.attachmentsAllowlist = isBlank(attachmentsAllowlist)
                                    ? Set.of()
                                    : Arrays.stream(attachmentsAllowlist.split(",")).map(String::trim).collect(toUnmodifiableSet());
        this.malwareScanner = malwareScanner;
    }

    /// Uploads the file, provided as `uploader`'s input stream, and associates it with an [Attachment].
    ///
    /// The file processing — saving the input stream to a temporary file, inspecting its content, malware scanning, and copying it to the attachments location — runs outside a DB transaction.
    /// Only the creation or retrieval of the associated [Attachment] runs in a transaction, which is scoped to [#saveAttachment(AttachmentUploader, String)].
    /// If this method is invoked within an existing transaction, [#saveAttachment(AttachmentUploader, String)] joins it.
    /// Consequently, a failure to create or retrieve the [Attachment] rolls back the existing transaction.
    /// A failure during the file processing, such as a restricted file type or detected malware, leaves the existing transaction that wraps the call intact.
    ///
    @Override
    public AttachmentUploader save(final AttachmentUploader uploader) {
        uploader.getEventSourceSubject().ifPresent(ess -> ess.publish(5));
        if (uploader.getInputStream() == null) {
            LOGGER.fatal(() -> "[%s] Input stream is missing when attempting to upload [%s].".formatted(getUser(), uploader.getOrigFileName()));
            throw failure(ERR_MISSING_INPUT_STREAM);
        }

        final Path tmpPath = Paths.get(new File(tmpFileName()).toURI());
        final String sha1;
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA1");
            uploader.getEventSourceSubject().ifPresent(ess -> publishWithDelay(ess, 10));

            LOGGER.debug(() -> "[%s] Saving uploaded [%s] to tmp file [%s].".formatted(getUser(), uploader.getOrigFileName(), tmpPath));
            try (final InputStream is = uploader.getInputStream();
                 final DigestInputStream dis = new DigestInputStream(is, md) /* digest decorator to compute SHA1 checksum while reading a stream */ ) {

                // writing input stream to tmp file...
                Files.copy(dis, tmpPath);
                uploader.getEventSourceSubject().ifPresent(ess -> publishWithDelay(ess, 40));
            }

            if (DEBUG_DELAY_PROCESSING_TIME_MILLIS > 0) {
                if (RND.nextInt(300) > 160) {
                    throw new RuntimeException("This is a purposeful DEBUG exception to model file uploading/processing errors.");
                }
            }

            // Convert digest to string for target file creation
            final byte[] digest = md.digest();
            sha1 = HexString.bufferToHex(digest, 0, digest.length);
            uploader.getEventSourceSubject().ifPresent(ess -> publishWithDelay(ess, 65));

            // Validate the file nature
            canAcceptFile(uploader, tmpPath, getUser()).ifFailure(Result::throwRuntime);

            // Copy the file to the attachments location, unless a file with the same content is already there
            final File targetFile = new File(targetFileName(sha1));
            if (!targetFile.exists()) {
                final Path targetPath = Paths.get(targetFile.toURI());
                Files.copy(tmpPath, targetPath);
                uploader.getEventSourceSubject().ifPresent(ess -> publishWithDelay(ess, 80));
            }

        } catch (final Exception ex) {
            LOGGER.fatal(() -> "[%s] Failed to upload [%s].".formatted(getUser(), uploader.getOrigFileName()), ex);
            throw failure(ex);
        } finally {
            // Delete the tmp file, and log a warning if it could not be deleted
            try {
                Files.deleteIfExists(tmpPath);
            } catch (final IOException ex) {
                LOGGER.warn(() -> "[%s] Could not remove tmp file [%s].".formatted(getUser(), tmpPath), ex);
            }
            uploader.getEventSourceSubject().ifPresent(ess -> publishWithDelay(ess, 85));
        }

        return saveAttachment(uploader, sha1);
    }

    /// Creates and persists an [Attachment] for the file with checksum `sha1`, or retrieves an existing one if the same file was uploaded before, and assigns it as `uploader`'s key.
    /// The file itself should already be present in the attachments location.
    ///
    @SessionRequired
    protected AttachmentUploader saveAttachment(final AttachmentUploader uploader, final String sha1) {
        LOGGER.debug(()-> "[%s] Creating an attachment for uploaded [%s].".formatted(getUser(), uploader.getOrigFileName()));
        final Attachment attachment = co$(Attachment.class).new_()
                .setSha1(sha1)
                .setOrigFileName(uploader.getOrigFileName())
                .setLastModified(uploader.getLastModified())
                .setMime(uploader.getMime());
        try {
            final Attachment savedAttachment = co$(Attachment.class).save(attachment);
            uploader.setKey(savedAttachment);
            LOGGER.debug(() -> "[%s] New attachment [%s] is created successfully.".formatted(getUser(), attachment));
            uploader.getEventSourceSubject().ifPresent(ess -> publishWithDelay(ess, 95));
        } catch (final EntityAlreadyExists ex) {
            uploader.getEventSourceSubject().ifPresent(ess -> ess.publish(90));
            LOGGER.debug(() -> "[%s] Attachment [%s] already exists. Reusing existing.".formatted(getUser(), attachment));
            final Attachment existingAttachment = co(Attachment.class).findByEntityAndFetch(co(Attachment.class).getFetchProvider().fetchModel(), attachment);
            if (existingAttachment == null) {
                final String errAttachmentNotFound = ERR_ATTACHMENT_NOT_FOUND.formatted(attachment);
                LOGGER.error(errAttachmentNotFound);
                throw failure(errAttachmentNotFound);
            }
            uploader.setKey(existingAttachment);
        }

        // Make sure we report 100% completion
        LOGGER.debug(() -> "[%s] Completed attachment uploading of [%s] successfully.".formatted(getUser(), uploader.getOrigFileName()));
        uploader.getEventSourceSubject().ifPresent(ess -> publishWithDelay(ess, 100));

        return uploader;
    }

    private Result canAcceptFile(final AttachmentUploader uploader, final Path tmpPath, final User user) throws IOException {
        try (final InputStream is = Files.newInputStream(tmpPath);
             final BufferedInputStream bis = new BufferedInputStream(is))
        {
            final var mime = detectMimeType(bis, uploader.getOrigFileName());
            LOGGER.debug(() -> "[%s] Mime type for uploaded file [%s] identified as [%s], and provided as [%s].".formatted(getUser(), uploader.getOrigFileName(), mime, uploader.getMime()));
            final var check = checkMimeType(uploader, empty(), mime, user, WARN_RESTRICTED_MIME, ERR_RESTRICTED_MIME);
            if (!check.isSuccessful()) {
                return check;
            }
            // It is possible that MIME for the uploader is already specified.
            // Nevertheless, use Tika's MIME to ensure that the validated MIME is associated with the uploader.
            uploader.setMime(mime);
        }

        // In the case of some archive files, we can inspect their contents.
        final var res = inspectArchive(uploader, tmpPath, user);
        // If the MIME inspection result is not successful, return that result.
        if (!res.isSuccessful()) {
            return res;
        }
        // Otherwise, perform malware scanning and return the result of scanning.
        return switch(malwareScanner.scan(tmpPath)) {
            case Ok(String info) -> successful();
            case Found(String info) -> {
                LOGGER.error(() -> "[%s] Attempt to upload infected file [%s]: [%s].".formatted(getUser(), uploader.getOrigFileName(), info));
                yield failure(ERR_INFECTION_FOUND);
            }
            case ScannerError(String info) -> {
                LOGGER.error(() -> "[%s] Malware scanner reported an error while scanning file [%s]: %s%n".formatted(getUser(), uploader.getOrigFileName(), info));
                yield failure(ERR_MALWARE_SCANNING);
            }
            case ScannerNotAvailable(String info) -> {
                LOGGER.error(() -> "[%s] Malware scanner was not available to scan file [%s].".formatted(getUser(), uploader.getOrigFileName()));
                yield failure(info);
            }
        };
    }

    /// Determines the type of a file from its content and name.
    /// Reads as much of `stream` as this requires, and returns to the position where it was.
    ///
    private static String detectMimeType(final BufferedInputStream stream, final String fileName) throws IOException {
        final Metadata meta = new Metadata();
        meta.set(TikaCoreProperties.RESOURCE_NAME_KEY, fileName);
        final MediaType mediaType = PARSER.getDetector().detect(stream, meta);
        // application/x-tika-ooxml     application/vnd.openxmlformats-officedocument.wordprocessingml.document
        // application/x-tika-ooxml     application/vnd.openxmlformats-officedocument.spreadsheetml.sheet
        // application/x-tika-msoffice  application/vnd.ms-excel
        // application/x-tika-msoffice  application/msword

        // MediaType may contain other parameters in its toString, such as charset, which are not relevant for our purpose.
        // This is why we need to extract MIME as type/subtype.
        return mediaType.getType() + "/" + mediaType.getSubtype();
    }

    /// Checks the types of files in a ZIP, TAR or GZIP archive, by the same rules as for a file that is uploaded by itself.
    /// The result is successful for a file of any other type.
    ///
    /// The content of files is not parsed, so neither the size of a file nor a damage to it affects the inspection.
    /// An archive that cannot be read is refused, as it could contain files of restricted types.
    ///
    private Result inspectArchive(final AttachmentUploader uploader, final Path path, final User user) {
        try {
            return switch (FileTypes.fromMime(uploader.getMime())) {
                case ZIP -> inspectZipArchive(uploader, path, user);
                case TAR -> inspectTarArchive(uploader, path, user);
                case GZIP -> inspectGzipArchive(uploader, path, user);
                case OTHER -> successful();
            };
        } catch (final Exception ex) {
            LOGGER.warn(() -> "[%s] Error while inspecting archive [%s]. Aborting the file upload.".formatted(user, uploader.getOrigFileName()), ex);
            return failure(ERR_UNREADABLE_ARCHIVE);
        }
    }

    /// Inspects the files that are listed in the central directory of a ZIP archive, which is what the programs that extract files rely on.
    /// Reading an archive from its beginning (`ZipInputStream`) would silently stop at any data between its files.
    ///
    private Result inspectZipArchive(final AttachmentUploader uploader, final Path path, final User user) throws IOException {
        try (final ZipFile zipFile = ZipFile.builder().setPath(path).get()) {
            for (final var entry : Collections.list(zipFile.getEntries())) {
                if (entry.getGeneralPurposeBit().usesEncryption()) {
                    LOGGER.error(() -> "[%s] Could not extract encrypted zip archive [%s]. Aborting the file upload.".formatted(user, uploader.getOrigFileName()));
                    return failure(ERR_ENCRYPTED_ZIP);
                }
                try (final BufferedInputStream stream = new BufferedInputStream(zipFile.getInputStream(entry))) {
                    final Result check = inspectArchivedFile(uploader, entry.getName(), stream, user);
                    if (!check.isSuccessful()) {
                        return check;
                    }
                }
            }
        }
        return successful();
    }

    private Result inspectTarArchive(final AttachmentUploader uploader, final Path path, final User user) throws IOException {
        try (final InputStream stream = new BufferedInputStream(Files.newInputStream(path))) {
            return inspectTarEntries(uploader, stream, user);
        }
    }

    /// Unlike the other archives, GZIP is a single compressed file, which is often a TAR archive.
    ///
    private Result inspectGzipArchive(final AttachmentUploader uploader, final Path path, final User user) throws IOException {
        try (final InputStream input = Files.newInputStream(path);
             final BufferedInputStream stream = new BufferedInputStream(new GZIPInputStream(input)))
        {
            // The name affects the type, so it should be the one that the file has once it is extracted, e.g., `script.sh` for `script.sh.gz`.
            final var fileName = GzipUtils.getUncompressedFileName(uploader.getOrigFileName());
            return FileTypes.fromMime(detectMimeType(stream, fileName)) == TAR
                   ? inspectTarEntries(uploader, stream, user)
                   : inspectArchivedFile(uploader, fileName, stream, user);
        }
    }

    private Result inspectTarEntries(final AttachmentUploader uploader, final InputStream stream, final User user) throws IOException {
        final var archiveStream = new TarArchiveInputStream(stream);
        TarArchiveEntry entry;
        while ((entry = archiveStream.getNextEntry()) != null) {
            // The archive stream ends where the current entry ends, so buffering does not affect the next entry.
            final Result check = inspectArchivedFile(uploader, entry.getName(), new BufferedInputStream(archiveStream), user);
            if (!check.isSuccessful()) {
                return check;
            }
        }
        return successful();
    }

    /// Checks the type of a file in an archive.
    ///
    /// Folders, links and empty files have no content, and there is nothing to check.
    /// The files that macOS adds to archives are ignored, as people are not aware of them.
    ///
    /// An archive inside of an archive is refused even if its type is permitted, as its files are not inspected.
    ///
    private Result inspectArchivedFile(final AttachmentUploader uploader, final String entryName, final BufferedInputStream stream, final User user) throws IOException {
        stream.mark(DS_STORE_SIGNATURE.length);
        final byte[] head = stream.readNBytes(DS_STORE_SIGNATURE.length);
        stream.reset();
        if (head.length == 0 || isAddedByMacOs(entryName, head)) {
            return successful();
        }

        final var mime = detectMimeType(stream, entryName);
        final Result check = checkMimeType(uploader, of(entryName), mime, user, WARN_RESTRICTED_MIME_IN_ARCHIVE, ERR_RESTRICTED_MIME_IN_ARCHIVE);
        if (!check.isSuccessful()) {
            return check;
        }
        if (FileTypes.fromMime(mime) != OTHER) {
            LOGGER.warn(() -> WARN_ARCHIVE_IN_ARCHIVE.formatted(uploader.getOrigFileName(), entryName, user));
            return failure(ERR_ARCHIVE_IN_ARCHIVE);
        }
        return successful();
    }

    /// Recognises a file by both its name and content, so that other files cannot be disguised as such.
    ///
    private static boolean isAddedByMacOs(final String entryName, final byte[] head) {
        final var fileName = entryName.substring(entryName.lastIndexOf('/') + 1);
        return fileName.startsWith("._") && startsWith(head, APPLE_DOUBLE_SIGNATURE) ||
               fileName.equals(".DS_Store") && startsWith(head, DS_STORE_SIGNATURE);
    }

    private static boolean startsWith(final byte[] bytes, final byte[] prefix) {
        return bytes.length >= prefix.length && Arrays.equals(bytes, 0, prefix.length, prefix, 0, prefix.length);
    }

    /**
     * Checks `mime` against allowlist or denylist, if allowlist is empty.
     * <p>
     * If `mime` pertains to an archive entry, `maybeArchiveEntryName` should not be empty and should include the entry name.
     * <p>
     * If `mime` pertains to the whole file, `maybeArchiveEntryName` should be empty.
     *
     * @return  A successful result if `mime` is allowed.
     */
    private Result checkMimeType(
            final AttachmentUploader uploader,
            final Optional<String> maybeArchiveEntryName,
            final String mime,
            final User user,
            final String logWarningTemplate,
            final String errorTemplate) {
        if (attachmentsAllowlist.isEmpty()) {
            if (ATTACHMENTS_DENYLIST.contains(mime)) {
                LOGGER.warn(() -> maybeArchiveEntryName.map(entryName -> logWarningTemplate.formatted(uploader.getOrigFileName(), entryName, mime, user))
                                                       .orElseGet(() -> logWarningTemplate.formatted(uploader.getOrigFileName(), mime, user)));
                return failuref(errorTemplate, mime);
            }
        }
        else if (!attachmentsAllowlist.contains(mime)) {
            LOGGER.warn(() -> maybeArchiveEntryName.map(entryName -> logWarningTemplate.formatted(uploader.getOrigFileName(), entryName, mime, user))
                                                   .orElseGet(() -> logWarningTemplate.formatted(uploader.getOrigFileName(), mime, user)));
            return failuref(errorTemplate, mime);
        }
        return successful();
    }

    /**
     * A convenient method for DEBUG purposes to mimic long-running file uploads/processing.
     *
     * @param ess
     * @param prc
     */
    private static void publishWithDelay(final AbstractSubjectKind<Integer> ess, final int prc) {
        if (DEBUG_DELAY_PROCESSING_TIME_MILLIS > 0) {
            try {
                Thread.sleep(RND.nextInt(DEBUG_DELAY_PROCESSING_TIME_MILLIS));
            } catch (final InterruptedException ex) {
                LOGGER.debug("Interrupted during debug sleep.", ex);
            }
        }
        ess.publish(prc);
    }

    private String tmpFileName() {
        return attachmentsLocation + File.separator  + getUsername() + "_" + randomUUID().toString() + ".tmp";
    }

    private String targetFileName(final String sha1) {
        return attachmentsLocation + File.separator  + sha1;
    }

}
