package ua.com.fielden.platform.attachment;

import com.google.common.base.Ticker;
import com.google.inject.Inject;
import com.google.inject.name.Named;
import jakarta.annotation.Nullable;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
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
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.GZIPInputStream;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toUnmodifiableSet;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.replaceChars;
import static org.apache.commons.lang3.StringUtils.stripEnd;
import static org.apache.commons.lang3.StringUtils.substringAfterLast;
import static org.apache.commons.lang3.StringUtils.substringBefore;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.attachment.FileTypes.OTHER;
import static ua.com.fielden.platform.attachment.FileTypes.TAR;
import static ua.com.fielden.platform.attachment.FileTypes.ZIP;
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

    public static final String
            WARN_RESTRICTED_MIME = "An attempt to load file [%s] with a restricted mime type [%s] by user [%s].",
            WARN_RESTRICTED_MIME_IN_ARCHIVE = "An attempt to load archive [%s] with entry [%s] of a restricted mime type [%s] by user [%s].",
            WARN_RESTRICTED_EXTENSION = "An attempt to load file [%s] with a restricted extension [%s] by user [%s].",
            WARN_RESTRICTED_EXTENSION_IN_ARCHIVE = "An attempt to load archive [%s] with entry [%s] with a restricted extension [%s] by user [%s].",
            WARN_ARCHIVE_IN_ARCHIVE = "An attempt to load archive [%s] with another archive [%s] by user [%s].",
            WARN_INCONSISTENT_ARCHIVE = "An attempt to load archive [%s] with data that does not match the list of its files by user [%s].",
            WARN_TOO_MANY_FILES_IN_ARCHIVE = "An attempt to load archive [%s] with more than [%s] files and folders by user [%s].",
            WARN_INSPECTION_TIME_IS_OVER = "An attempt to load archive [%s] that could not be inspected in [%s] seconds by user [%s].";

    public static final String
            ERR_RESTRICTED_MIME = "Files of type [%s] are not supported.",
            ERR_RESTRICTED_MIME_IN_ARCHIVE = "Archives with files of type [%s] are not supported.",
            ERR_RESTRICTED_EXTENSION = "Files with extension [%s] are not supported.",
            ERR_RESTRICTED_EXTENSION_IN_ARCHIVE = "Archives with files with extension [%s] are not supported.",
            ERR_MISSING_INPUT_STREAM = "Input stream was not provided.",
            ERR_ATTACHMENT_NOT_FOUND = "Attachment [%s] could not be located.",
            ERR_ENCRYPTED_ZIP = "Encrypted ZIP files are not supported.",
            ERR_ARCHIVE_IN_ARCHIVE = "Archives with other archives are not supported.",
            ERR_UNREADABLE_ARCHIVE = "The archive could not be read, and its files could not be checked.",
            ERR_INCONSISTENT_ARCHIVE = "The archive has data that does not match the list of its files. Please create the archive again.",
            ERR_TOO_MANY_FILES_IN_ARCHIVE = "Archives with more than [%s] files and folders are not supported.",
            ERR_INSPECTION_TIME_IS_OVER = "It takes too long to check the files in the archive. Please split them into several archives.",
            ERR_INFECTION_FOUND = "Infection found. This incident will be reported.",
            ERR_MALWARE_SCANNING = "An error was encountered during malware scanning.";

    /// The type of each file in an archive is determined, which takes a fraction of a millisecond, so their number is limited.
    static final int MAX_FILES_IN_ARCHIVE = 10_000;

    /// The inspection of the maximum number of files takes a few seconds, so this time is sufficient even if the server is busy.
    static final Duration MAX_INSPECTION_TIME = Duration.ofSeconds(30);

    /// The first bytes of the files that macOS adds to archives: `._*`, which are in the AppleDouble format, and `.DS_Store`.
    private static final byte[]
            APPLE_DOUBLE_SIGNATURE = {0x00, 0x05, 0x16, 0x07},
            DS_STORE_SIGNATURE = {0x00, 0x00, 0x00, 0x01, 'B', 'u', 'd', '1'};

    /// The first bytes of a ZIP archive that has files.
    private static final byte[] ZIP_SIGNATURE = {'P', 'K', 0x03, 0x04};

    /// The type of a file if neither its content nor its name reveals a more specific one.
    private static final String UNKNOWN_MIME = MediaType.OCTET_STREAM.toString();

    /// Spaces of all kinds, control characters, and those that only affect the presentation of a text.
    private static final Pattern INVISIBLE_CHARACTER = Pattern.compile("[\\s\\p{Z}\\p{C}]");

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
            final var extensionCheck = checkExtension(uploader, empty(), user);
            if (!extensionCheck.isSuccessful()) {
                return extensionCheck;
            }
            // It is possible that MIME for the uploader is already specified.
            // Nevertheless, use Tika's MIME to ensure that the validated MIME is associated with the uploader.
            uploader.setMime(mime);
        }

        // In the case of some archive files, we can inspect their contents.
        final var res = inspectArchive(uploader, tmpPath, user, Ticker.systemTicker());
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
    /// @param stream  `null` to determine the type only from the name
    /// @param filePath  `null` to determine the type only from the content
    ///
    private static String detectMimeType(final @Nullable InputStream stream, final @Nullable String filePath) throws IOException {
        final Metadata meta = new Metadata();
        if (filePath != null) {
            // Tika takes the name for a URI, so it would ignore, for example, everything after `#`.
            meta.set(TikaCoreProperties.RESOURCE_NAME_KEY, replaceChars(fileNameOf(filePath), "#?:", "___"));
        }
        final MediaType mediaType = PARSER.getDetector().detect(stream, meta);
        // application/x-tika-ooxml     application/vnd.openxmlformats-officedocument.wordprocessingml.document
        // application/x-tika-ooxml     application/vnd.openxmlformats-officedocument.spreadsheetml.sheet
        // application/x-tika-msoffice  application/vnd.ms-excel
        // application/x-tika-msoffice  application/msword

        // MediaType may contain other parameters in its toString, such as charset, which are not relevant for our purpose.
        // This is why we need to extract MIME as type/subtype.
        return mediaType.getType() + "/" + mediaType.getSubtype();
    }

    /// Returns the name that a file gets when it is saved.
    ///
    /// Most programs ignore everything after a zero character, and Windows ignores dots and spaces at the end of a name.
    ///
    private static String fileNameOf(final String filePath) {
        final var path = stripEnd(substringBefore(filePath, "\0"), ". ");
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /// Returns the extension that a file gets when it is saved, in lower case and without the dot, or an empty string if it gets none.
    /// Characters that are not visible are disregarded, so that they cannot disguise an extension.
    ///
    private static String extensionOf(final String filePath) {
        final var fileName = stripEnd(INVISIBLE_CHARACTER.matcher(fileNameOf(filePath)).replaceAll(""), ".");
        return substringAfterLast(fileName, ".").toLowerCase(Locale.ROOT);
    }

    /// Checks the types and extensions of files in a ZIP, TAR or GZIP archive, by the same rules as for a file that is uploaded by itself.
    /// The result is successful for a file of any other type.
    ///
    /// The content of files is not parsed, so neither the size of a file nor a damage to it affects the inspection.
    /// An archive that cannot be read is refused, as it could contain files of restricted types.
    ///
    /// Programs extract files from a ZIP archive even if it begins with other data, by which its type is determined.
    /// Therefore, a file with the name of a ZIP archive is always inspected as such.
    ///
    /// Inspects the files in an archive, and returns a successful result for a file that is not an archive.
    ///
    /// @param ticker  measures the time of the inspection, which is limited
    ///
    Result inspectArchive(final AttachmentUploader uploader, final Path path, final User user, final Ticker ticker) {
        final var time = new InspectionTime(ticker, MAX_INSPECTION_TIME, () -> {
            LOGGER.warn(() -> WARN_INSPECTION_TIME_IS_OVER.formatted(uploader.getOrigFileName(), MAX_INSPECTION_TIME.toSeconds(), user));
            return failure(ERR_INSPECTION_TIME_IS_OVER);
        });
        try {
            final var type = FileTypes.fromMime(uploader.getMime());
            final Result check = switch (type) {
                case ZIP -> inspectZipArchive(uploader, path, user, time);
                case TAR -> inspectTarArchive(uploader, path, user, time);
                case GZIP -> inspectGzipArchive(uploader, path, user, time);
                case OTHER -> successful();
            };
            return check.isSuccessful() && type != ZIP && hasNameOfZipArchive(uploader.getOrigFileName())
                   ? inspectZipArchive(uploader, path, user, time)
                   : check;
        } catch (final Result ex) {
            return ex;
        } catch (final Exception ex) {
            LOGGER.warn(() -> "[%s] Error while inspecting archive [%s]. Aborting the file upload.".formatted(user, uploader.getOrigFileName()), ex);
            return failure(ERR_UNREADABLE_ARCHIVE);
        }
    }

    /// Inspects the files that are listed in the central directory of a ZIP archive.
    /// Some programs extract files by their local headers instead, so an archive is refused unless both describe the same files.
    ///
    private Result inspectZipArchive(final AttachmentUploader uploader, final Path path, final User user, final InspectionTime time) throws IOException, DataFormatException {
        try (final ZipFile zipFile = ZipFile.builder().setPath(path).setIgnoreLocalFileHeader(true).get();
             final ZipLocalHeaders localHeaders = new ZipLocalHeaders(path))
        {
            final var entries = Collections.list(zipFile.getEntriesInPhysicalOrder());
            if (entries.size() > MAX_FILES_IN_ARCHIVE) {
                return tooManyFilesInArchive(uploader, user);
            }
            if (entries.stream().anyMatch(entry -> entry.getGeneralPurposeBit().usesEncryption())) {
                LOGGER.error(() -> "[%s] Could not extract encrypted zip archive [%s]. Aborting the file upload.".formatted(user, uploader.getOrigFileName()));
                return failure(ERR_ENCRYPTED_ZIP);
            }
            if (!localHeaders.match(entries)) {
                return inconsistentArchive(uploader, user);
            }
            for (final var entry : entries) {
                try (final InputStream stream = time.limit(new BufferedInputStream(zipFile.getInputStream(entry)))) {
                    final Result check = inspectArchivedFile(uploader, localHeaders.namesOf(entry), stream, user);
                    if (!check.isSuccessful()) {
                        return check;
                    }
                }
            }
        }
        return successful();
    }

    private Result inspectTarArchive(final AttachmentUploader uploader, final Path path, final User user, final InspectionTime time) throws IOException {
        try (final InputStream stream = time.limit(new BufferedInputStream(Files.newInputStream(path)))) {
            return inspectTarEntries(uploader, stream, user, time);
        }
    }

    /// Unlike the other archives, GZIP is a single compressed file, which is often a TAR archive.
    ///
    private Result inspectGzipArchive(final AttachmentUploader uploader, final Path path, final User user, final InspectionTime time) throws IOException {
        try (final InputStream input = Files.newInputStream(path);
             final InputStream stream = time.limit(new BufferedInputStream(new GZIPInputStream(input))))
        {
            // The name affects the type, so it should be the one that the file has once it is extracted, e.g., `script.sh` for `script.sh.gz`.
            final var fileName = GzipUtils.getUncompressedFileName(fileNameOf(uploader.getOrigFileName()));
            final var names = new LinkedHashSet<String>();
            names.add(fileName);
            nameInGzipArchive(path).ifPresent(names::add);
            if (FileTypes.fromMime(detectMimeType(stream, fileName)) == TAR) {
                // Some programs only decompress the TAR archive, which gets one of these names.
                for (final var name : names) {
                    final Result check = checkExtension(uploader, of(name), user);
                    if (!check.isSuccessful()) {
                        return check;
                    }
                }
                return inspectTarEntries(uploader, stream, user, time);
            }
            return inspectArchivedFile(uploader, names, stream, user);
        }
    }

    /// Returns the name that a file had when it was compressed, if a GZIP archive has it.
    /// Some programs give this name to the extracted file.
    ///
    private static Optional<String> nameInGzipArchive(final Path path) throws IOException {
        try (final InputStream input = Files.newInputStream(path);
             final GzipCompressorInputStream stream = new GzipCompressorInputStream(input))
        {
            return Optional.ofNullable(stream.getMetaData().getFileName());
        }
    }

    private Result inspectTarEntries(final AttachmentUploader uploader, final InputStream stream, final User user, final InspectionTime time) throws IOException {
        final var archiveStream = new TarHeadersInputStream(stream);
        TarArchiveEntry entry;
        int count = 0;
        while ((entry = archiveStream.getNextEntry()) != null) {
            count++;
            if (count > MAX_FILES_IN_ARCHIVE) {
                return tooManyFilesInArchive(uploader, user);
            }
            final boolean canHaveContent = !(entry.isLink() || entry.isSymbolicLink() || entry.isFIFO() || entry.isCharacterDevice() || entry.isBlockDevice());
            if (!canHaveContent && entry.getSize() > 0) {
                // Most programs ignore the size of such an entry, and take its content for the files that follow.
                return inconsistentArchive(uploader, user);
            }
            final var names = archiveStream.namesOf(entry);
            final Result check = canHaveContent
                                 // The archive stream ends where the current entry ends, so buffering does not affect the next entry.
                                 ? inspectArchivedFile(uploader, names, time.limit(new BufferedInputStream(archiveStream)), user)
                                 : inspectNamesOfArchivedFile(uploader, names, user);
            if (!check.isSuccessful()) {
                return check;
            }
        }
        return successful();
    }

    private static Result inconsistentArchive(final AttachmentUploader uploader, final User user) {
        LOGGER.warn(() -> WARN_INCONSISTENT_ARCHIVE.formatted(uploader.getOrigFileName(), user));
        return failure(ERR_INCONSISTENT_ARCHIVE);
    }

    private static Result tooManyFilesInArchive(final AttachmentUploader uploader, final User user) {
        LOGGER.warn(() -> WARN_TOO_MANY_FILES_IN_ARCHIVE.formatted(uploader.getOrigFileName(), MAX_FILES_IN_ARCHIVE, user));
        return failuref(ERR_TOO_MANY_FILES_IN_ARCHIVE, MAX_FILES_IN_ARCHIVE);
    }

    /// Checks the type and the extension of a file in an archive.
    ///
    /// Folders and empty files have no content, and there is nothing to check.
    ///
    /// The files that macOS adds to archives are permitted, as people are not aware of them.
    /// They are recognised by both their names and content.
    /// `._report.pdf` accompanies `report.pdf`, so the type that its name states needs to be permitted too.
    ///
    /// An archive inside of an archive is refused even if its type is permitted, as its files are not inspected.
    ///
    /// @param names  all names of the file in the archive; each of them may be the one that the extracted file gets
    /// @param stream  the content of the file, which can be read repeatedly with [InputStream#mark(int)] and [InputStream#reset()]
    ///
    private Result inspectArchivedFile(final AttachmentUploader uploader, final Set<String> names, final InputStream stream, final User user) throws IOException {
        stream.mark(DS_STORE_SIGNATURE.length);
        final byte[] head = stream.readNBytes(DS_STORE_SIGNATURE.length);
        stream.reset();
        if (head.length == 0) {
            return successful();
        }
        final var fileNames = new HashSet<String>();
        for (final var name : names) {
            final var fileName = fileNameOf(name);
            if (fileNames.add(fileName)) {
                final Result check = inspectArchivedFile(uploader, name, fileName, head, stream, user);
                if (!check.isSuccessful()) {
                    return check;
                }
            }
        }
        return successful();
    }

    private Result inspectArchivedFile(final AttachmentUploader uploader, final String entryName, final String fileName, final byte[] head, final InputStream stream, final User user) throws IOException {
        if (fileName.equals(".DS_Store") && startsWith(head, DS_STORE_SIGNATURE)) {
            return successful();
        }
        if (fileName.startsWith("._") && startsWith(head, APPLE_DOUBLE_SIGNATURE)) {
            return inspectNameOfArchivedFile(uploader, entryName, fileName.substring(2), user);
        }

        final var mime = detectMimeType(stream, fileName);
        // Documents of some types are ZIP archives (e.g., DOCX), and a ZIP archive with the name of such a document is taken for one, unless the name is disregarded.
        final boolean isArchive = FileTypes.fromMime(mime) != OTHER ||
                                  hasNameOfZipArchive(fileName) ||
                                  startsWith(head, ZIP_SIGNATURE) && FileTypes.fromMime(detectMimeType(stream, null)) == ZIP;
        return checkArchivedFile(uploader, entryName, mime, isArchive, user);
    }

    private Result inspectNamesOfArchivedFile(final AttachmentUploader uploader, final Set<String> names, final User user) throws IOException {
        for (final var name : names) {
            final Result check = inspectNameOfArchivedFile(uploader, name, name, user);
            if (!check.isSuccessful()) {
                return check;
            }
        }
        return successful();
    }

    /// Checks the extension of a file in an archive, and the type that its name states, if it does, for a file whose content does not reveal how it can be used.
    /// Such are links, which have the content of other files, and the files that macOS adds to archives.
    ///
    private Result inspectNameOfArchivedFile(final AttachmentUploader uploader, final String entryName, final String fileName, final User user) throws IOException {
        final var mime = detectMimeType(null, fileName);
        return UNKNOWN_MIME.equals(mime)
               ? checkExtension(uploader, of(entryName), user)
               : checkArchivedFile(uploader, entryName, mime, FileTypes.fromMime(mime) != OTHER, user);
    }

    private Result checkArchivedFile(final AttachmentUploader uploader, final String entryName, final String mime, final boolean isArchive, final User user) {
        final Result typeCheck = checkMimeType(uploader, of(entryName), mime, user, WARN_RESTRICTED_MIME_IN_ARCHIVE, ERR_RESTRICTED_MIME_IN_ARCHIVE);
        final Result check = typeCheck.isSuccessful() ? checkExtension(uploader, of(entryName), user) : typeCheck;
        if (check.isSuccessful() && isArchive) {
            LOGGER.warn(() -> WARN_ARCHIVE_IN_ARCHIVE.formatted(uploader.getOrigFileName(), entryName, user));
            return failure(ERR_ARCHIVE_IN_ARCHIVE);
        }
        return check;
    }

    private static boolean hasNameOfZipArchive(final String fileName) throws IOException {
        return FileTypes.fromMime(detectMimeType(null, fileName)) == ZIP;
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

    /// Checks the extension of a file against [#ATTACHMENTS_EXTENSIONS_DENYLIST], and the allowlist, which can permit an extension explicitly (e.g., by `.rar`).
    ///
    /// @param maybeArchiveEntryName  the name of a file in the archive, or empty to check the uploaded file itself
    ///
    private Result checkExtension(final AttachmentUploader uploader, final Optional<String> maybeArchiveEntryName, final User user) {
        final var extension = extensionOf(maybeArchiveEntryName.orElseGet(uploader::getOrigFileName));
        if (!ATTACHMENTS_EXTENSIONS_DENYLIST.contains(extension) || attachmentsAllowlist.contains("." + extension)) {
            return successful();
        }
        LOGGER.warn(() -> maybeArchiveEntryName.map(entryName -> WARN_RESTRICTED_EXTENSION_IN_ARCHIVE.formatted(uploader.getOrigFileName(), entryName, extension, user))
                                               .orElseGet(() -> WARN_RESTRICTED_EXTENSION.formatted(uploader.getOrigFileName(), extension, user)));
        return failuref(maybeArchiveEntryName.isPresent() ? ERR_RESTRICTED_EXTENSION_IN_ARCHIVE : ERR_RESTRICTED_EXTENSION, extension);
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
