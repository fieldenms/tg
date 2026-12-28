package ua.com.fielden.platform.attachment;

import com.google.common.base.Ticker;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipParameters;
import org.junit.Test;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static java.util.Arrays.copyOf;
import static java.util.stream.Collectors.toSet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static ua.com.fielden.platform.attachment.AttachmentUploaderCo.ATTACHMENTS_EXTENSIONS_DENYLIST;
import static ua.com.fielden.platform.attachment.AttachmentUploaderDao.*;

/// A test case for the inspection of files in archives, which are uploaded as attachments.
///
/// The test configuration permits plain text, PDF and DOCX files, and ZIP, TAR and GZIP archives.
/// Shell scripts represent files of restricted types that are recognised by their content, and batch files those that are recognised only by their names.
///
/// Most tests go through all kinds of archives that can have several files, see [Kind].
///
public class AttachmentArchiveInspectionTest extends AbstractDaoTestCase {

    private static final String
            ERR_SCRIPT_IN_ARCHIVE = ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("application/x-sh"),
            ERR_BATCH_FILE_IN_ARCHIVE = ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("application/x-bat"),
            // The type of such a file is not recognised, neither by its content nor by its name.
            ERR_HTA_IN_ARCHIVE = ERR_RESTRICTED_EXTENSION_IN_ARCHIVE.formatted("hta");

    private static final byte[]
            TEXT = bytes("Just a text.\n"),
            SCRIPT = bytes("#!/bin/sh\necho hello\n"),
            // Only the name of such a file reveals its type.
            BATCH_FILE = bytes("echo hello\r\n"),
            NO_CONTENT = {},
            // Tika extracts at most 100,000 characters from a file, unless told otherwise.
            LARGE_TEXT = bytes("Just a text.\n".repeat(20_000)),
            DAMAGED_PDF = bytes("%PDF-1.4\nThe rest is missing."),
            // The beginning of the files that macOS adds to archives.
            APPLE_DOUBLE = {0x00, 0x05, 0x16, 0x07, 0x00, 0x02, 0x00, 0x00, 'M', 'a', 'c', ' ', 'O', 'S', ' ', 'X'},
            DS_STORE = {0x00, 0x00, 0x00, 0x01, 'B', 'u', 'd', '1', 0x00, 0x00, 0x10, 0x00, 0x00, 0x00, 0x08, 0x00};

    // --------------------------------------------------------------------------------
    // : Files of restricted types are found wherever they are in an archive.

    @Test
    public void archive_with_a_restricted_file_is_refused() {
        forEachKind(kind -> assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, file("script.sh", SCRIPT)));
    }

    @Test
    public void restricted_file_in_a_folder_is_found() {
        forEachKind(kind -> assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, folder("folder/"), file("folder/readme.txt", TEXT), folder("folder/sub/"), file("folder/sub/script.sh", SCRIPT)));
    }

    @Test
    public void restricted_file_after_an_empty_file_is_found() {
        forEachKind(kind -> assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, file("empty.txt", NO_CONTENT), file("script.sh", SCRIPT)));
    }

    @Test
    public void restricted_file_after_a_large_text_file_is_found() {
        forEachKind(kind -> assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, file("large.txt", LARGE_TEXT), file("script.sh", SCRIPT)));
    }

    @Test
    public void restricted_file_after_a_damaged_file_is_found() {
        forEachKind(kind -> assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, file("damaged.pdf", DAMAGED_PDF), file("script.sh", SCRIPT)));
    }

    @Test
    public void restricted_file_with_the_name_of_a_permitted_one_is_found() {
        forEachKind(kind -> assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, file("readme.txt", SCRIPT)));
    }

    @Test
    public void file_of_unknown_type_is_refused() {
        forEachKind(kind -> assertRefused(ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("application/octet-stream"), kind, file("data", new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9})));
    }

    @Test
    public void restricted_file_in_a_zip_archive_that_has_other_data_before_its_files_is_found() {
        final var archive = concat(bytes("This is not a part of the archive."), Kind.ZIP.archive(file("script.sh", SCRIPT)));
        assertRefused(ERR_SCRIPT_IN_ARCHIVE, "archive.zip", archive);
    }

    @Test
    public void compressed_restricted_file_is_refused_whether_or_not_its_name_reflects_this() {
        assertRefused(ERR_SCRIPT_IN_ARCHIVE, "script.sh.gz", gzip(SCRIPT));
        assertRefused(ERR_SCRIPT_IN_ARCHIVE, "readme.txt.gz", gzip(SCRIPT));
        assertRefused(ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("application/octet-stream"), "data.gz", gzip(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9}));
    }

    @Test
    public void type_of_a_compressed_file_that_only_its_name_reveals_is_determined_without_the_extension_of_the_archive() {
        assertRefused(ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("application/x-bat"), "script.bat.gz", gzip(bytes("echo hello\r\n")));
    }

    // --------------------------------------------------------------------------------
    // : Archives with permitted files are accepted.

    @Test
    public void archive_with_permitted_files_in_folders_is_accepted() {
        forEachKind(kind -> assertAccepted(kind, folder("folder/"), file("folder/readme.txt", TEXT), folder("folder/sub/"), file("folder/sub/readme.txt", TEXT), folder("folder/none/")));
    }

    @Test
    public void files_are_accepted_in_an_archive_if_they_are_accepted_by_themselves() throws IOException {
        // An additional line at the end makes the content unique to this test case.
        // Files are stored by their checksums, and other test cases, which may be run at the same time, upload and delete the same documents.
        final var docx = concat(Files.readAllBytes(Path.of(uploaderCo().attachmentsLocation, "document.docx")), bytes("\n"));
        final var pdf = concat(Files.readAllBytes(Path.of(uploaderCo().attachmentsLocation, "document.pdf")), bytes("\n"));
        final var files = List.of(file("document.docx", docx), file("document.pdf", pdf), file("damaged.pdf", DAMAGED_PDF), file("large.txt", LARGE_TEXT));

        files.forEach(file -> assertAccepted(file.name, file.content));
        forEachKind(kind -> assertAccepted(kind, files.toArray(File[]::new)));
        files.forEach(file -> assertAccepted(file.name + ".gz", gzip(file.content)));
    }

    @Test
    public void files_without_content_are_accepted_whatever_their_names_are() {
        forEachKind(kind -> assertAccepted(kind, file(".gitkeep", NO_CONTENT), file("empty.sh", NO_CONTENT), file("readme.txt", TEXT)));
        assertAccepted("empty.gz", gzip(NO_CONTENT));
    }

    @Test
    public void archive_without_files_is_accepted() {
        forEachKind(kind -> assertAccepted(kind));
    }

    @Test
    public void links_in_tar_archives_are_accepted() {
        for (final byte linkType : new byte[] {TarConstants.LF_LINK, TarConstants.LF_SYMLINK}) {
            forEachKindOfTar(kind -> assertAccepted(kind, file("readme.txt", TEXT), new File("link.txt", NO_CONTENT, linkType), new File("link", NO_CONTENT, linkType)));
        }
    }

    @Test
    public void files_with_long_names_in_tar_archives_are_accepted() {
        // The header has space for 100 characters, to which the name is cut, and ends with `.sh`.
        final var name = "a".repeat(97) + ".sheet.txt";
        final var pax = TarArchiveOutputStream.LONGFILE_POSIX;
        final var gnu = TarArchiveOutputStream.LONGFILE_GNU;
        for (final int longFileMode : new int[] {pax, gnu}) {
            assertAccepted("archive.tar", tar(longFileMode, file(name, TEXT), file("other-" + name, TEXT), file("readme.txt", TEXT)));
        }

        // Another extended header may be between the one with the long name and the header.
        final var archive = tar(new File("header", bytes(name + '\0'), TarConstants.LF_GNUTYPE_LONGNAME),
                                new File("header", bytes("12 uid=1000\n"), TarConstants.LF_GNUTYPE_LONGLINK),
                                file("a".repeat(96) + ".sh", TEXT));
        for (final byte type : new byte[] {TarConstants.LF_GNUTYPE_LONGLINK, TarConstants.LF_PAX_GLOBAL_EXTENDED_HEADER}) {
            // The type of the second header, which follows the first one and its content.
            archive[2 * 512 + 156] = type;
            assertAccepted("archive.tar", archive);
        }
    }

    // --------------------------------------------------------------------------------
    // : Limits, without which a small archive could occupy a processor for minutes, or take all memory.

    @Test
    public void archive_with_too_many_files_is_refused() {
        final var files = new File[MAX_FILES_IN_ARCHIVE + 1];
        for (int i = 0; i < files.length; i++) {
            files[i] = i % 2 == 0 ? folder(i + "/") : file(i + ".txt", NO_CONTENT);
        }
        forEachKind(kind -> {
            assertAccepted(kind, copyOf(files, MAX_FILES_IN_ARCHIVE));
            assertRefused("Archives with more than [10000] files and folders are not supported.", kind, files);
        });
    }

    @Test
    public void inspection_stops_if_it_takes_too_long() throws IOException {
        final var smallFile = file("readme.txt", TEXT);
        // The whole file is read to get to the next one.
        final var largeFile = file("large.txt", bytes("Just a text.\n".repeat(400_000)));
        // Such a document is read until its type is recognised, i.e., as a whole.
        final var document = zip(IntStream.range(0, 4000).mapToObj(i -> file("word/%s.xml".formatted(i), TEXT)).toArray(File[]::new));

        forEachKind(kind -> {
            final var name = "archive" + kind.extension;
            assertSuccessful(inspectSlowly(name, kind.archive(smallFile, file("other.txt", TEXT))));
            assertFailure(ERR_INSPECTION_TIME_IS_OVER, inspectSlowly(name, kind.archive(file("report.docx", document), smallFile)));
        });
        forEachKindOfTar(kind -> assertFailure(ERR_INSPECTION_TIME_IS_OVER, inspectSlowly("archive" + kind.extension, kind.archive(largeFile, smallFile))));

        assertSuccessful(inspectSlowly("readme.txt.gz", gzip(TEXT)));
        assertFailure(ERR_INSPECTION_TIME_IS_OVER, inspectSlowly("report.docx.gz", gzip(document)));
    }

    @Test
    public void length_of_headers_in_tar_archives_is_limited() {
        final int half = TarHeadersInputStream.MAX_HEADERS_LENGTH / 2;
        final var smallFile = file("readme.txt", TEXT);
        // The content of files does not count.
        final var largeFile = file("large.txt", bytes("Just a text.\n".repeat(200_000)));
        for (final byte type : new byte[] {TarConstants.LF_PAX_EXTENDED_HEADER_LC, TarConstants.LF_GNUTYPE_LONGNAME}) {
            forEachKindOfTar(kind -> {
                assertAccepted(kind, longHeader(type, half), largeFile, longHeader(type, half), smallFile);
                assertRefused(ERR_UNREADABLE_ARCHIVE, kind, longHeader(type, 2 * half), smallFile);
            });
        }
        forEachKindOfTar(kind -> {
            // All headers of a file count together.
            assertRefused(ERR_UNREADABLE_ARCHIVE, kind, longHeader(TarConstants.LF_PAX_EXTENDED_HEADER_LC, half), longHeader(TarConstants.LF_GNUTYPE_LONGNAME, half), smallFile);
        });

        // The list of regions with data in a sparse file, which precedes its content, counts too: their number, and the position and size of each.
        final var paxHeader = new File("header", bytes("22 GNU.sparse.major=1\n22 GNU.sparse.minor=0\n25 GNU.sparse.realsize=0\n"), TarConstants.LF_PAX_EXTENDED_HEADER_LC);
        forEachKindOfTar(kind -> {
            final int count = half / 4;
            assertAccepted(kind, paxHeader, file("sparse.txt", bytes(count + "\n" + "0\n0\n".repeat(count))), smallFile);
            assertRefused(ERR_UNREADABLE_ARCHIVE, kind, paxHeader, file("sparse.txt", bytes(2 * count + "\n" + "0\n0\n".repeat(2 * count))), smallFile);
        });
    }

    // --------------------------------------------------------------------------------
    // : Files that macOS adds to archives.

    @Test
    public void files_added_by_macOS_are_ignored() {
        forEachKind(kind -> assertAccepted(kind,
                                           file("folder/readme.txt", TEXT),
                                           file("folder/.DS_Store", DS_STORE),
                                           file("folder/._readme.txt", APPLE_DOUBLE),
                                           file("__MACOSX/folder/._readme.txt", APPLE_DOUBLE),
                                           file("._folder", APPLE_DOUBLE),
                                           file("._data.unknown", APPLE_DOUBLE)));
    }

    @Test
    public void restricted_file_after_the_files_added_by_macOS_is_found() {
        forEachKind(kind -> assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, file(".DS_Store", DS_STORE), file("._script", APPLE_DOUBLE), file("script", SCRIPT)));
    }

    @Test
    public void other_files_cannot_be_disguised_as_those_added_by_macOS() {
        forEachKind(kind -> {
            // The name is not sufficient ...
            assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, file("__MACOSX/._script.sh", SCRIPT));
            assertRefused(ERR_SCRIPT_IN_ARCHIVE, kind, file(".DS_Store", SCRIPT));
            assertRefused(ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("application/octet-stream"), kind, file("._data", new byte[] {0x00}));
            // ... and neither is the content.
            assertRefused(ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("multipart/appledouble"), kind, file("data", APPLE_DOUBLE));
            assertRefused(ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("application/octet-stream"), kind, file("data", DS_STORE));
            assertRefused(ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("application/octet-stream"), kind, file("folder.DS_Store", DS_STORE));
        });
    }

    @Test
    public void files_added_by_macOS_are_refused_if_their_names_state_a_restricted_type() {
        forEachKind(kind -> {
            assertRefused(ERR_BATCH_FILE_IN_ARCHIVE, kind, file("__MACOSX/._notes.bat", APPLE_DOUBLE));
            assertRefused(ERR_ARCHIVE_IN_ARCHIVE, kind, file("__MACOSX/._inner.zip", APPLE_DOUBLE));
        });
    }

    // --------------------------------------------------------------------------------
    // : Names of files.

    @Test
    public void type_is_determined_from_the_name_that_a_file_gets_when_it_is_saved() {
        for (final var name : List.of("notes.bat", "NOTES.BAT",
                                      // Windows ignores these characters.
                                      "notes.bat.", "notes.bat ", "notes.bat. .",
                                      // Most programs ignore what follows the zero character.
                                      "notes.bat\0.txt",
                                      // Tika ignores a part of such a name, unless told otherwise.
                                      "notes.txt#1.bat", "notes.txt?1.bat", "notes:1.bat", "//notes.bat"))
        {
            assertRefused(ERR_RESTRICTED_MIME.formatted("application/x-bat"), name, BATCH_FILE);
            assertRefused(ERR_BATCH_FILE_IN_ARCHIVE, Kind.ZIP, file("folder/" + name, BATCH_FILE));
            // An archive gets the name `notes.bat` too if this name is followed by the zero character.
            assertRefused(name.contains("\0") ? ERR_RESTRICTED_EXTENSION.formatted("bat") : ERR_BATCH_FILE_IN_ARCHIVE, name + ".gz", gzip(BATCH_FILE));
        }
        assertRefused(ERR_BATCH_FILE_IN_ARCHIVE, "notes.bat.gz.", gzip(BATCH_FILE));
    }

    @Test
    public void special_characters_in_names_of_permitted_files_do_not_matter() {
        forEachKind(kind -> assertAccepted(kind, file("100% ready.txt", TEXT), file("10:30 #1?.txt", TEXT), file("bat#1.txt", TEXT), file("bat.", TEXT)));
    }

    @Test
    public void file_in_a_zip_archive_is_checked_by_all_of_its_names() {
        final var archive = Kind.ZIP.archive(file("notes.txt", BATCH_FILE));
        final var listedName = lastCentralDirectoryHeader(archive) + 46;
        // The local header is at the beginning of the archive.
        for (final int namePosition : new int[] {30, listedName}) {
            final var archiveWithOtherName = archive.clone();
            System.arraycopy(bytes("notes.bat"), 0, archiveWithOtherName, namePosition, "notes.bat".length());
            assertRefused(ERR_BATCH_FILE_IN_ARCHIVE, "archive.zip", archiveWithOtherName);
        }
    }

    @Test
    public void file_in_a_tar_archive_is_checked_by_all_of_its_names() {
        final var header = new File("header", bytes("18 path=notes.txt\n"), TarConstants.LF_PAX_EXTENDED_HEADER_LC);
        assertRefused(ERR_BATCH_FILE_IN_ARCHIVE, "archive.tar", tar(new File("header", bytes("18 path=notes.bat\n"), TarConstants.LF_PAX_EXTENDED_HEADER_LC), file("readme.txt", BATCH_FILE)));

        final var permitted = tar(header, file("readme.txt", BATCH_FILE));
        final var restricted = tar(header, file("notes.bat", BATCH_FILE));
        for (final byte type : new byte[] {TarConstants.LF_PAX_EXTENDED_HEADER_LC, TarConstants.LF_PAX_EXTENDED_HEADER_UC, TarConstants.LF_PAX_GLOBAL_EXTENDED_HEADER}) {
            // The type of the extended header, which is at the beginning of the archives.
            permitted[156] = restricted[156] = type;
            assertAccepted("archive.tar", permitted);
            assertRefused(ERR_BATCH_FILE_IN_ARCHIVE, "archive.tar", restricted);
        }
    }

    @Test
    public void file_in_a_tar_archive_with_repeated_extended_headers_is_refused() {
        final var paxHeader = bytes("18 path=notes.txt\n");
        final var longName = bytes("notes.txt\0");
        forEachKindOfTar(kind -> {
            assertRefused(ERR_UNREADABLE_ARCHIVE, kind, new File("header", paxHeader, TarConstants.LF_PAX_EXTENDED_HEADER_LC), new File("header", paxHeader, TarConstants.LF_PAX_EXTENDED_HEADER_UC), file("readme.txt", TEXT));
            assertRefused(ERR_UNREADABLE_ARCHIVE, kind, new File("header", longName, TarConstants.LF_GNUTYPE_LONGNAME), new File("header", longName, TarConstants.LF_GNUTYPE_LONGNAME), file("readme.txt", TEXT));
            assertRefused(ERR_UNREADABLE_ARCHIVE, kind, new File("header", longName, TarConstants.LF_GNUTYPE_LONGLINK), new File("header", longName, TarConstants.LF_GNUTYPE_LONGLINK), file("readme.txt", TEXT));
        });

        // Global headers remain in memory, so there can be only one in the whole archive.
        final var header = new File("header", paxHeader, TarConstants.LF_PAX_EXTENDED_HEADER_LC);
        final var archive = tar(header, file("readme.txt", TEXT), header, file("readme.txt", TEXT));
        archive[156] = TarConstants.LF_PAX_GLOBAL_EXTENDED_HEADER;
        assertAccepted("archive.tar", archive);
        // The type of the second extended header; each file takes a block for its header, and another one for its content.
        archive[4 * 512 + 156] = TarConstants.LF_PAX_GLOBAL_EXTENDED_HEADER;
        assertRefused(ERR_UNREADABLE_ARCHIVE, "archive.tar", archive);
    }

    @Test
    public void compressed_file_is_checked_by_the_name_that_it_had() throws IOException {
        assertAccepted("notes.txt.gz", gzip("readme.txt", BATCH_FILE));
        assertRefused(ERR_BATCH_FILE_IN_ARCHIVE, "notes.txt.gz", gzip("notes.bat", BATCH_FILE));
    }

    @Test
    public void links_are_checked_by_their_names() {
        for (final byte linkType : new byte[] {TarConstants.LF_LINK, TarConstants.LF_SYMLINK}) {
            forEachKindOfTar(kind -> assertRefused(ERR_BATCH_FILE_IN_ARCHIVE, kind, file("notes.txt", BATCH_FILE), new File("notes.bat", NO_CONTENT, linkType)));
        }
    }

    // --------------------------------------------------------------------------------
    // : Extensions of files.

    @Test
    public void files_with_restricted_extensions_are_refused_whatever_their_content_is() {
        ATTACHMENTS_EXTENSIONS_DENYLIST.forEach(extension -> assertRefused(ERR_RESTRICTED_EXTENSION.formatted(extension), "notes." + extension, DAMAGED_PDF));
        for (final var content : List.of(TEXT, DAMAGED_PDF, Kind.ZIP.archive(file("readme.txt", TEXT)), Kind.TAR.archive(file("readme.txt", TEXT)))) {
            assertRefused(ERR_RESTRICTED_EXTENSION.formatted("hta"), "notes.hta", content);
        }
    }

    @Test
    public void files_with_restricted_extensions_are_refused_in_archives() {
        for (final var content : List.of(TEXT, DAMAGED_PDF)) {
            forEachKind(kind -> assertRefused(ERR_HTA_IN_ARCHIVE, kind, file("readme.txt", TEXT), file("folder/notes.hta", content)));
            assertRefused(ERR_HTA_IN_ARCHIVE, "notes.hta.gz", gzip(content));
        }
    }

    @Test
    public void extension_is_recognised_however_it_is_written() {
        for (final var name : List.of("notes.HTA", "notes.txt.hta", ".hta",
                                      "notes.hta.", "notes.hta ", "notes.hta. .", "notes.hta\0.txt",
                                      // Characters that are not visible: a space without a line break, a space without a width, a tabulator, and one that reverses the text that follows.
                                      "notes.hta\u00A0", "notes.hta.\u200B", "notes.h\u200Bta", "notes.hta\t", "notes\u202Etxt.hta"))
        {
            assertRefused(ERR_RESTRICTED_EXTENSION.formatted("hta"), name, TEXT);
            assertRefused(ERR_HTA_IN_ARCHIVE, Kind.ZIP, file("folder/" + name, TEXT));
        }
    }

    @Test
    public void restricted_extension_in_another_part_of_a_name_does_not_matter() {
        for (final var name : List.of("hta", "hta.txt", "notes.hta.txt", "notes.hta1", "notes.hta_", "notes-hta")) {
            assertAccepted(name, TEXT);
            forEachKind(kind -> assertAccepted(kind, file("folder.hta/" + name, TEXT)));
        }
    }

    @Test
    public void extension_is_checked_in_all_names_of_a_file() throws IOException {
        final var archive = Kind.ZIP.archive(file("notes.txt", TEXT));
        for (final int namePosition : new int[] {30, lastCentralDirectoryHeader(archive) + 46}) {
            final var archiveWithOtherName = archive.clone();
            System.arraycopy(bytes("notes.hta"), 0, archiveWithOtherName, namePosition, "notes.hta".length());
            assertRefused(ERR_HTA_IN_ARCHIVE, "archive.zip", archiveWithOtherName);
        }
        assertRefused(ERR_HTA_IN_ARCHIVE, "notes.txt.gz", gzip("notes.hta", TEXT));
        // A compressed file that is a TAR archive by its content.
        final var tar = Kind.TAR.archive(file("readme.txt", TEXT));
        assertRefused(ERR_HTA_IN_ARCHIVE, "notes.hta.gz", gzip(tar));
        assertRefused(ERR_HTA_IN_ARCHIVE, "archive.tar.gz", gzip("notes.hta", tar));
    }

    @Test
    public void extension_is_checked_for_links_and_for_files_added_by_macOS() {
        for (final byte linkType : new byte[] {TarConstants.LF_LINK, TarConstants.LF_SYMLINK}) {
            forEachKindOfTar(kind -> assertRefused(ERR_HTA_IN_ARCHIVE, kind, file("notes.txt", TEXT), new File("notes.hta", NO_CONTENT, linkType)));
        }
        forEachKind(kind -> assertRefused(ERR_HTA_IN_ARCHIVE, kind, file("__MACOSX/._notes.hta", APPLE_DOUBLE)));
    }

    @Test
    public void restricted_extension_is_accepted_only_if_the_allowlist_has_it_in_addition_to_the_type_of_the_file() {
        final var archive = Kind.ZIP.archive(file("notes.hta", TEXT));
        assertSuccessful(inspectWithAllowlist("text/plain, .hta", archive));
        assertFailure(ERR_HTA_IN_ARCHIVE, inspectWithAllowlist("text/plain", archive));
        assertFailure(ERR_HTA_IN_ARCHIVE, inspectWithAllowlist("text/plain, .js, hta", archive));
        assertFailure(ERR_RESTRICTED_MIME_IN_ARCHIVE.formatted("text/plain"), inspectWithAllowlist(".hta", archive));
        assertFailure(ERR_HTA_IN_ARCHIVE, inspectWithAllowlist("", archive));
        assertSuccessful(inspectWithAllowlist("", Kind.ZIP.archive(file("notes.txt", TEXT))));
    }

    // --------------------------------------------------------------------------------
    // : Files that only some programs extract.

    @Test
    public void zip_archive_with_a_file_that_is_not_listed_is_refused() {
        // The list of files is at the end of an archive, so the first archive is taken for other data.
        final var archives = concat(Kind.ZIP.archive(file("script.sh", SCRIPT)), Kind.ZIP.archive(file("readme.txt", TEXT)));
        assertRefused(ERR_INCONSISTENT_ARCHIVE, "archive.zip", archives);
    }

    @Test
    public void tar_archive_with_an_entry_that_has_content_but_should_not_is_refused() {
        for (final byte type : new byte[] {TarConstants.LF_LINK, TarConstants.LF_SYMLINK, TarConstants.LF_CHR, TarConstants.LF_BLK, TarConstants.LF_FIFO}) {
            forEachKindOfTar(kind -> assertRefused(ERR_INCONSISTENT_ARCHIVE, kind, file("readme.txt", TEXT), new File("entry", TEXT, type)));
        }
    }

    @Test
    public void tar_archive_with_a_file_after_its_end_is_refused() {
        // Two empty blocks are at the end, but some programs continue after a single one.
        final var archive = tar(file("readme.txt", TEXT), file("empty.txt", NO_CONTENT), file("script.sh", SCRIPT));
        Arrays.fill(archive, 2 * 512, 3 * 512, (byte) 0);
        assertRefused(ERR_UNREADABLE_ARCHIVE, "archive.tar", archive);
    }

    @Test
    public void tar_archive_with_a_sparse_file_is_refused_if_its_header_is_continued() {
        // The header is followed by a block that continues it, and a block with the content of the file.
        final var block = file("block", NO_CONTENT);
        final var archive = tar(file("sparse.txt", NO_CONTENT), block, block, file("readme.txt", TEXT));
        archive[156] = TarConstants.LF_GNUTYPE_SPARSE;
        System.arraycopy(bytes("ustar  \0"), 0, archive, 257, 8);
        // The size, the only region with data (its position and size), the indication of the continuation, and the actual size.
        System.arraycopy(bytes("00000001000\0"), 0, archive, 124, 12);
        System.arraycopy(bytes("00000000000\00000000001000\0"), 0, archive, 386, 24);
        archive[482] = 1;
        System.arraycopy(bytes("00000001000\0"), 0, archive, 483, 12);
        // The second region, which is empty.
        Arrays.fill(archive, 512, 2 * 512, (byte) 0);
        System.arraycopy(bytes("00000001000\00000000000000\0"), 0, archive, 512, 24);
        Arrays.fill(archive, 2 * 512, 3 * 512, (byte) 'a');
        assertRefused(ERR_UNREADABLE_ARCHIVE, "archive.tar", archive);

        archive[482] = 0;
        // Without the continuation, the content follows the header.
        final var withoutContinuation = concat(copyOf(archive, 512), Arrays.copyOfRange(archive, 2 * 512, archive.length));
        assertAccepted("archive.tar", withoutContinuation);
    }

    @Test
    public void zip_archive_that_begins_with_a_document_is_inspected() {
        assertRefused(ERR_SCRIPT_IN_ARCHIVE, "archive.zip", concat(DAMAGED_PDF, Kind.ZIP.archive(file("script.sh", SCRIPT))));
        assertAccepted("archive.zip", concat(DAMAGED_PDF, Kind.ZIP.archive(file("readme.txt", TEXT))));
        // Without an archive.
        assertRefused(ERR_UNREADABLE_ARCHIVE, "archive.zip", DAMAGED_PDF);
        assertAccepted("document.pdf", DAMAGED_PDF);
    }

    // --------------------------------------------------------------------------------
    // : Archives inside of archives.

    @Test
    public void archive_with_another_archive_is_refused_even_if_all_files_are_permitted() {
        forEachKind(outer -> forEachKind(inner -> assertRefused(ERR_ARCHIVE_IN_ARCHIVE, outer, file("readme.txt", TEXT), file("inner" + inner.extension, inner.archive(file("readme.txt", TEXT))))));
        forEachKind(outer -> assertRefused(ERR_ARCHIVE_IN_ARCHIVE, outer, file("readme.txt.gz", gzip(TEXT))));
    }

    @Test
    public void archive_with_another_archive_is_refused_if_its_name_does_not_reflect_this() {
        final var archive = Kind.ZIP.archive(file("readme.txt", TEXT));
        forEachKind(kind -> assertRefused(ERR_ARCHIVE_IN_ARCHIVE, kind, file("readme.txt", archive)));
        // A document of this type is a ZIP archive, but not every ZIP archive is such a document.
        forEachKind(kind -> assertRefused(ERR_ARCHIVE_IN_ARCHIVE, kind, file("document.docx", archive)));
    }

    @Test
    public void archive_with_another_archive_is_refused_if_the_other_one_begins_with_a_document() {
        final var archive = concat(DAMAGED_PDF, Kind.ZIP.archive(file("readme.txt", TEXT)));
        forEachKind(kind -> assertRefused(ERR_ARCHIVE_IN_ARCHIVE, kind, file("inner.zip", archive)));
    }

    @Test
    public void compressed_archive_other_than_tar_is_refused() {
        assertRefused(ERR_ARCHIVE_IN_ARCHIVE, "archive.zip.gz", gzip(Kind.ZIP.archive(file("readme.txt", TEXT))));
        assertRefused(ERR_ARCHIVE_IN_ARCHIVE, "readme.txt.gz.gz", gzip(gzip(TEXT)));
    }

    // --------------------------------------------------------------------------------
    // : Archives that cannot be read.

    @Test
    public void incomplete_archive_is_refused() {
        forEachKind(kind -> {
            // Random content does not compress, so the first file takes more than a half of the archive.
            final var archive = kind.archive(file("large.txt", incompressibleText(50_000)), file("readme.txt", TEXT));
            assertRefused(ERR_UNREADABLE_ARCHIVE, "archive" + kind.extension, copyOf(archive, archive.length / 2));
        });
    }

    @Test
    public void file_that_is_an_archive_only_by_its_name_is_refused() {
        final var data = new byte[1024];
        Arrays.fill(data, (byte) 1);
        assertRefused(ERR_UNREADABLE_ARCHIVE, "archive.zip", data);
        assertRefused(ERR_UNREADABLE_ARCHIVE, "archive.tar", data);
        assertRefused(ERR_UNREADABLE_ARCHIVE, "archive.gz", data);
    }

    @Test
    public void zip_archive_with_an_encrypted_file_among_others_is_refused() {
        final var archive = Kind.ZIP.archive(file("readme.txt", TEXT), file("secret.txt", TEXT));
        // The lowest bit of the flags.
        archive[lastCentralDirectoryHeader(archive) + 8] |= 1;
        assertRefused(ERR_ENCRYPTED_ZIP, "archive.zip", archive);
    }

    @Test
    public void zip_archive_with_an_unsupported_compression_method_is_refused() {
        final var archive = Kind.ZIP.archive(file("readme.txt", TEXT));
        // PPMd, both in the local header, which is at the beginning of the archive, and in the central directory.
        archive[8] = 98;
        archive[lastCentralDirectoryHeader(archive) + 10] = 98;
        assertRefused(ERR_UNREADABLE_ARCHIVE, "archive.zip", archive);
    }

    // --------------------------------------------------------------------------------
    // : Utilities.

    /// The kinds of archives that can have several files.
    ///
    private enum Kind {
        ZIP(".zip"), TAR(".tar"), TAR_GZ(".tar.gz"), TGZ(".tgz");

        final String extension;

        Kind(final String extension) {
            this.extension = extension;
        }

        byte[] archive(final File... files) {
            return switch (this) {
                case ZIP -> zip(files);
                case TAR -> tar(files);
                case TAR_GZ, TGZ -> gzip(tar(files));
            };
        }
    }

    /// Returns the result of an inspection during which 0.1 s pass each time when the clock is read.
    ///
    private Result inspectSlowly(final String fileName, final byte[] content) {
        final var ticker = new Ticker() {
            private long time;

            @Override
            public long read() {
                return time += Duration.ofMillis(100).toNanos();
            }
        };
        return inspect(uploaderCo(), fileName, content, ticker);
    }

    /// Inspects a ZIP archive as if application property `attachments.allowlist` had value `allowlist`.
    ///
    private Result inspectWithAllowlist(final String allowlist, final byte[] content) {
        final var co = new AttachmentUploaderDao(uploaderCo().attachmentsLocation, allowlist, new NoOpMalwareScanner());
        return inspect(co, "archive.zip", content, Ticker.systemTicker());
    }

    private Result inspect(final AttachmentUploaderDao co, final String fileName, final byte[] content, final Ticker ticker) {
        final var uploader = new_(AttachmentUploader.class);
        uploader.setOrigFileName(fileName);
        uploader.setMime(fileName.endsWith(".zip") ? "application/zip" : fileName.endsWith(".tar") ? "application/x-tar" : "application/gzip");
        final Path file = Path.of(uploaderCo().attachmentsLocation, "inspected-" + UUID.randomUUID());
        try {
            Files.write(file, content);
            try {
                return co.inspectArchive(uploader, file, getUser(), ticker);
            } finally {
                Files.delete(file);
            }
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /// A file or a folder in an archive.
    ///
    private record File(String name, byte[] content, byte tarType) {}

    private static File file(final String name, final byte[] content) {
        return new File(name, content, TarConstants.LF_NORMAL);
    }

    private static File folder(final String name) {
        assertTrue("The name of a folder in an archive ends with a slash.", name.endsWith("/"));
        return new File(name, NO_CONTENT, TarConstants.LF_DIR);
    }

    /// @param type  the type of an extended header
    ///
    private static File longHeader(final byte type, final int length) {
        if (type == TarConstants.LF_GNUTYPE_LONGNAME) {
            return new File("header", bytes("a".repeat(length - 5) + ".txt\0"), type);
        }
        final var start = "%s comment=".formatted(length);
        return new File("header", bytes(start + "a".repeat(length - start.length() - 1) + '\n'), type);
    }

    @FunctionalInterface
    private interface KindTest {
        void test(Kind kind);
    }

    private static void forEachKind(final KindTest test) {
        forEachKind(List.of(Kind.values()), test);
    }

    private static void forEachKindOfTar(final KindTest test) {
        forEachKind(List.of(Kind.TAR, Kind.TAR_GZ), test);
    }

    private static void forEachKind(final List<Kind> kinds, final KindTest test) {
        for (final var kind : kinds) {
            try {
                test.test(kind);
            } catch (final AssertionError ex) {
                throw new AssertionError("%s: %s".formatted(kind, ex.getMessage()), ex);
            }
        }
    }

    private void assertAccepted(final Kind kind, final File... files) {
        assertAccepted("archive" + kind.extension, kind.archive(files));
    }

    /// Asserts that a file is accepted, and that its content is stored unchanged.
    ///
    private void assertAccepted(final String fileName, final byte[] content) {
        final Attachment attachment;
        try {
            attachment = upload(fileName, content);
        } catch (final Result ex) {
            throw new AssertionError("[%s] should have been accepted: %s".formatted(fileName, ex.getMessage()), ex);
        }
        assertEquals(fileName, attachment.getOrigFileName());
        final var storedFile = Path.of(uploaderCo().attachmentsLocation, attachment.getSha1());
        try {
            assertThat(storedFile).hasBinaryContent(content);
            Files.delete(storedFile);
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void assertSuccessful(final Result result) {
        assertTrue(result.getMessage(), result.isSuccessful());
    }

    private static void assertFailure(final String expectedError, final Result result) {
        assertFalse(result.isSuccessful());
        assertEquals(expectedError, result.getMessage());
    }

    private void assertRefused(final String expectedError, final Kind kind, final File... files) {
        assertRefused(expectedError, "archive" + kind.extension, kind.archive(files));
    }

    /// Asserts that a file is refused, and that nothing remains of it.
    ///
    private void assertRefused(final String expectedError, final String fileName, final byte[] content) {
        final var storedFilesBefore = storedFilesWith(content);
        try {
            assertThatThrownBy(() -> upload(fileName, content))
                    .isInstanceOf(Result.class)
                    .hasMessage(expectedError);
        } finally {
            final var newFiles = new HashSet<>(storedFilesWith(content));
            newFiles.removeAll(storedFilesBefore);
            newFiles.forEach(file -> assertTrue(file.toFile().delete()));
            assertThat(newFiles).as("files that remain of [%s]", fileName).isEmpty();
        }
    }

    private Attachment upload(final String fileName, final byte[] content) {
        final var uploader = new_(AttachmentUploader.class);
        uploader.setOrigFileName(fileName).setInputStream(new ByteArrayInputStream(content));
        return uploaderCo().save(uploader).getKey();
    }

    private AttachmentUploaderDao uploaderCo() {
        return co(AttachmentUploader.class);
    }

    /// Returns the files with `content` at the location of attachments, whether they are stored attachments or temporary files.
    /// Files with other content may belong to test cases that are run at the same time by other processes, which share the location.
    ///
    private Set<Path> storedFilesWith(final byte[] content) {
        try (final Stream<Path> files = Files.list(Path.of(uploaderCo().attachmentsLocation))) {
            return files.filter(file -> hasContent(file, content)).collect(toSet());
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static boolean hasContent(final Path file, final byte[] content) {
        try {
            return Files.size(file) == content.length && Arrays.equals(Files.readAllBytes(file), content);
        } catch (final NoSuchFileException ex) {
            // Another process has deleted its file in the meantime.
            return false;
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static byte[] zip(final File... files) {
        final var bytes = new ByteArrayOutputStream();
        try (final var out = new ZipOutputStream(bytes)) {
            for (final var file : files) {
                out.putNextEntry(new ZipEntry(file.name));
                out.write(file.content);
                out.closeEntry();
            }
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return bytes.toByteArray();
    }

    private static byte[] tar(final File... files) {
        return tar(TarArchiveOutputStream.LONGFILE_ERROR, files);
    }

    private static byte[] tar(final int longFileMode, final File... files) {
        final var bytes = new ByteArrayOutputStream();
        try (final var out = new TarArchiveOutputStream(bytes)) {
            out.setLongFileMode(longFileMode);
            for (final var file : files) {
                final var entry = new TarArchiveEntry(file.name, file.tarType);
                if (entry.isSymbolicLink() || entry.isLink()) {
                    entry.setLinkName("readme.txt");
                }
                entry.setSize(file.content.length);
                out.putArchiveEntry(entry);
                out.write(file.content);
                out.closeArchiveEntry();
            }
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return bytes.toByteArray();
    }

    private static byte[] gzip(final byte[] content) {
        final var bytes = new ByteArrayOutputStream();
        try (final var out = new GZIPOutputStream(bytes)) {
            out.write(content);
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return bytes.toByteArray();
    }

    /// @param originalName  the name that the compressed file had
    ///
    private static byte[] gzip(final String originalName, final byte[] content) throws IOException {
        final var bytes = new ByteArrayOutputStream();
        final var parameters = new GzipParameters();
        parameters.setFileName(originalName);
        try (final var out = new GzipCompressorOutputStream(bytes, parameters)) {
            out.write(content);
        }
        return bytes.toByteArray();
    }

    /// The position of the header in the central directory of a ZIP archive that describes its last file.
    ///
    private static int lastCentralDirectoryHeader(final byte[] archive) {
        for (int i = archive.length - 4; i >= 0; i--) {
            if (archive[i] == 'P' && archive[i + 1] == 'K' && archive[i + 2] == 1 && archive[i + 3] == 2) {
                return i;
            }
        }
        throw new AssertionError("Not a ZIP archive.");
    }

    private static byte[] incompressibleText(final int length) {
        final var random = new java.util.Random(1);
        final var text = new byte[length];
        for (int i = 0; i < length; i++) {
            text[i] = (byte) ('!' + random.nextInt('~' - '!'));
        }
        return text;
    }

    private static byte[] concat(final byte[] xs, final byte[] ys) {
        final var result = copyOf(xs, xs.length + ys.length);
        System.arraycopy(ys, 0, result, xs.length, ys.length);
        return result;
    }

    private static byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean saveDataPopulationScriptToFile() {
        return false;
    }

    @Override
    public boolean useSavedDataPopulationScript() {
        return false;
    }

}
