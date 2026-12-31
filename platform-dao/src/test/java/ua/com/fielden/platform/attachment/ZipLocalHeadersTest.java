package ua.com.fielden.platform.attachment;

import org.apache.commons.compress.archivers.zip.UnicodePathExtraField;
import org.apache.commons.compress.archivers.zip.Zip64ExtendedInformationExtraField;
import org.apache.commons.compress.archivers.zip.Zip64Mode;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipEightByteInteger;
import org.apache.commons.compress.archivers.zip.ZipExtraField;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipOutputStream;

import static java.nio.ByteOrder.LITTLE_ENDIAN;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Arrays.copyOf;
import static java.util.zip.ZipEntry.DEFLATED;
import static java.util.zip.ZipEntry.STORED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/// A test case for the comparison of local headers in a ZIP archive with its central directory.
///
/// Archives are written byte by byte, see [Archive], as programs would not create most of them.
/// They have a listed file `notes.txt`, which is followed by another listed file `last.txt`, unless stated otherwise.
/// File `hidden.sh` is not listed.
///
public class ZipLocalHeadersTest {

    private static final int
            HAS_DESCRIPTOR = 1 << 3,
            SIZE_IN_ZIP64 = 0xFFFFFFFF;

    private static final byte[]
            TEXT = "Just a text.\n".repeat(50).getBytes(UTF_8),
            OTHER_DATA = "This is not a part of the archive.".getBytes(UTF_8),
            LOCAL_HEADER_SIGNATURE = {'P', 'K', 3, 4};

    private static final byte[] HIDDEN_FILE = stored("hidden.sh", "#!/bin/sh\n".getBytes(UTF_8)).localFile();

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    // --------------------------------------------------------------------------------
    // : Descriptions match.

    @Test
    public void descriptions_match_in_archives_of_standard_libraries() throws Exception {
        assertMatch(true, archiveOfJdk(DEFLATED));
        assertMatch(true, archiveOfJdk(STORED));
        for (final var zip64Mode : Zip64Mode.values()) {
            assertMatch(true, archiveOfCommonsCompress(zip64Mode, true));
            assertMatch(true, archiveOfCommonsCompress(zip64Mode, false));
        }
    }

    @Test
    public void descriptions_match_in_an_archive_without_files() throws Exception {
        assertMatch(true, new Archive().bytes());
    }

    @Test
    public void descriptions_match_if_there_is_other_data_outside_of_files() throws Exception {
        assertMatch(true, new Archive().add(OTHER_DATA).file(stored("notes.txt", TEXT)).add(OTHER_DATA).file(deflated("last.txt", TEXT)).add(OTHER_DATA).bytes());
    }

    @Test
    public void descriptions_match_if_a_file_is_a_zip_archive_itself() throws Exception {
        // Random content does not compress, so the data of the compressed file has the local header as it is.
        final var document = withLastFile(new Archive().file(stored("document.xml", randomBytes(100_000)).withDescriptor()));
        for (final var file : List.of(stored("document.docx", document), stored("document.docx", document).withDescriptor(), deflated("document.docx", document), deflated("document.docx", document).withDescriptor())) {
            assertThat(file.data).containsSequence(LOCAL_HEADER_SIGNATURE);
            assertMatch(true, withLastFile(new Archive().file(file)));
        }
    }

    @Test
    public void descriptions_match_with_any_kind_of_data_descriptor() throws Exception {
        final var file = deflated("notes.txt", TEXT).withDescriptor();
        assertMatch(true, withLastFile(new Archive().file(file)));
        // The signature is optional.
        assertMatch(true, withLastFile(new Archive().file(file.withoutSizes(), file, ints(file.crc, file.compressedSize, file.size))));
        // The sizes may have 8 bytes.
        assertMatch(true, withLastFile(new Archive().file(file.withoutSizes(), file, ints(0x08074B50, file.crc, file.compressedSize, 0, file.size, 0))));
        // The sizes may be in the local header too.
        assertMatch(true, withLastFile(new Archive().file(file, file, ints())));
    }

    // --------------------------------------------------------------------------------
    // : Files that are not listed.

    @Test
    public void descriptions_differ_if_a_file_that_is_not_listed_is_before_between_or_after_the_listed_ones() throws Exception {
        final var file = stored("notes.txt", TEXT);
        assertMatch(false, withLastFile(new Archive().add(HIDDEN_FILE).file(file)));
        assertMatch(false, withLastFile(new Archive().file(file).add(HIDDEN_FILE)));
        assertMatch(false, new Archive().file(file).add(HIDDEN_FILE).bytes());
        assertMatch(false, withLastFile(new Archive().file(file).add(OTHER_DATA).add(HIDDEN_FILE).add(OTHER_DATA)));
    }

    @Test
    public void descriptions_differ_if_an_archive_that_lists_no_files_has_one() throws Exception {
        // An archive that starts with such a file cannot be opened at all.
        assertMatch(false, new Archive().add(OTHER_DATA).add(HIDDEN_FILE).bytes());
    }

    @Test
    public void descriptions_differ_if_the_data_of_a_listed_file_has_another_file_after_the_compressed_content() throws Exception {
        final var file = deflated("notes.txt", TEXT);
        final var fileWithHiddenOne = file.withData(concat(file.data, HIDDEN_FILE));
        assertMatch(false, withLastFile(new Archive().file(fileWithHiddenOne)));
        assertMatch(false, withLastFile(new Archive().file(fileWithHiddenOne.withDescriptor())));
    }

    @Test
    public void descriptions_differ_if_the_data_of_a_listed_file_has_another_file_after_a_data_descriptor() throws Exception {
        final var file = stored("notes.txt", TEXT);
        final var content = concat(TEXT, file.descriptor(), HIDDEN_FILE);
        assertMatch(false, withLastFile(new Archive().file(stored("notes.txt", content).withDescriptor())));
    }

    // --------------------------------------------------------------------------------
    // : Listed files with different descriptions.

    @Test
    public void descriptions_differ_if_a_file_with_content_is_listed_as_an_empty_one() throws Exception {
        final var empty = stored("notes.txt", new byte[0]);
        final var file = stored("notes.txt", TEXT);
        assertMatch(false, withLastFile(new Archive().file(file, empty, ints())));
        assertMatch(false, withLastFile(new Archive().file(file.withDescriptor().withoutSizes(), empty, file.descriptor())));
    }

    @Test
    public void descriptions_differ_if_the_sizes_differ() throws Exception {
        final var file = stored("notes.txt", TEXT);
        final int size = file.size;
        assertMatch(false, withLastFile(new Archive().file(file.withSizes(size - 1, size - 1), file, ints())));
        assertMatch(false, withLastFile(new Archive().file(file.withSizes(size + 1, size + 1), file, ints())));
        // Compression does not explain the difference, as the file is not compressed.
        assertMatch(false, withLastFile(new Archive().file(file.withSizes(size, size - 1), file, ints())));
        // The descriptor has the actual size.
        assertMatch(false, withLastFile(new Archive().file(file.withDescriptor().withoutSizes(), file, ints(0x08074B50, file.crc, size - 1, size - 1))));
    }

    @Test
    public void sizes_in_a_zip64_extra_field_are_compared() throws Exception {
        final var file = stored("notes.txt", TEXT);
        final var fileWithZip64 = file.withSizes(SIZE_IN_ZIP64, SIZE_IN_ZIP64);
        assertMatch(true, withLastFile(new Archive().file(fileWithZip64.with(zip64(TEXT.length)), file, ints())));
        assertMatch(false, withLastFile(new Archive().file(fileWithZip64.with(zip64(TEXT.length - 1)), file, ints())));
    }

    @Test
    public void descriptions_differ_if_the_checksums_differ() throws Exception {
        final var file = stored("notes.txt", TEXT);
        assertMatch(false, withLastFile(new Archive().file(file.withDescriptor().withoutSizes(), file, ints(0x08074B50, file.crc + 1, file.size, file.size))));
    }

    @Test
    public void descriptions_differ_if_the_compression_methods_differ() throws Exception {
        final var file = deflated("notes.txt", TEXT);
        assertMatch(false, withLastFile(new Archive().file(file, stored("notes.txt", file.data), ints())));
    }

    // --------------------------------------------------------------------------------
    // : Names.

    @Test
    public void all_names_of_a_file_are_returned() throws Exception {
        final var file = stored("local.txt", TEXT).with(unicodePath("local-юнікод.txt"));
        final var listed = stored("listed.txt", TEXT).with(unicodePath("listed-юнікод.txt"));
        assertThat(namesInArchive(new Archive().file(file, listed, ints()).bytes()))
                .containsExactly(Set.of("local.txt", "local-юнікод.txt", "listed.txt", "listed-юнікод.txt"));
    }

    @Test
    public void file_with_equal_names_has_one_name() throws Exception {
        final var file = stored("нотатки.txt", TEXT).with(unicodePath("нотатки.txt"));
        assertThat(namesInArchive(withLastFile(new Archive().file(file)))).containsExactly(Set.of("нотатки.txt"), Set.of("last.txt"));
    }

    // --------------------------------------------------------------------------------
    // : Damaged archives.

    @Test
    public void listed_file_without_a_local_header_is_an_error() {
        final var archive = withLastFile(new Archive().file(stored("notes.txt", TEXT)));
        archive[0] = 0;
        assertThatThrownBy(() -> match(archive)).isInstanceOf(ZipException.class);
    }

    @Test
    public void damaged_data_that_may_have_another_file_is_an_error() {
        // The first byte refers to a type of compression that does not exist.
        final var damagedData = concat(new byte[] {7}, HIDDEN_FILE);
        assertThatThrownBy(() -> match(withLastFile(new Archive().file(deflated("notes.txt", TEXT).withData(damagedData))))).isInstanceOf(DataFormatException.class);
    }

    @Test(timeout = 10_000)
    public void incomplete_data_has_no_place_for_another_file() throws Exception {
        final var document = deflated("document.docx", concat(HIDDEN_FILE, randomBytes(100_000)));
        final var incompleteData = copyOf(document.data, document.data.length / 2);
        assertThat(incompleteData).containsSequence(LOCAL_HEADER_SIGNATURE);
        assertMatch(true, withLastFile(new Archive().file(document.withData(incompleteData))));
    }

    // --------------------------------------------------------------------------------
    // : Utilities.

    private void assertMatch(final boolean expected, final byte[] archive) throws Exception {
        assertThat(match(archive)).isEqualTo(expected);
    }

    private boolean match(final byte[] archive) throws Exception {
        return withHeaders(archive, ZipLocalHeaders::match);
    }

    private List<Set<String>> namesInArchive(final byte[] archive) throws Exception {
        return withHeaders(archive, (headers, entries) -> {
            final var names = new ArrayList<Set<String>>();
            for (final var entry : entries) {
                names.add(headers.namesOf(entry));
            }
            return names;
        });
    }

    @FunctionalInterface
    private interface HeadersFunction<T> {
        T apply(ZipLocalHeaders headers, List<ZipArchiveEntry> entries) throws Exception;
    }

    private <T> T withHeaders(final byte[] archive, final HeadersFunction<T> function) throws Exception {
        final var path = Files.write(folder.newFile().toPath(), archive);
        try (final var zipFile = ZipFile.builder().setPath(path).setIgnoreLocalFileHeader(true).get();
             final var headers = new ZipLocalHeaders(path))
        {
            return function.apply(headers, Collections.list(zipFile.getEntriesInPhysicalOrder()));
        }
    }

    private static byte[] withLastFile(final Archive archive) {
        return archive.file(stored("last.txt", TEXT)).bytes();
    }

    private static byte[] archiveOfJdk(final int method) throws IOException {
        final var bytes = new ByteArrayOutputStream();
        try (final var out = new ZipOutputStream(bytes)) {
            for (final var name : List.of("folder/", "folder/notes.txt", "empty.txt")) {
                final var content = name.endsWith("notes.txt") ? TEXT : new byte[0];
                final var entry = new ZipEntry(name);
                entry.setMethod(method);
                if (method == STORED) {
                    entry.setSize(content.length);
                    entry.setCrc(Integer.toUnsignedLong(crc(content)));
                }
                out.putNextEntry(entry);
                out.write(content);
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    /// @param isStream  the archive is written to a stream, in which case the sizes cannot be written to local headers
    ///
    private byte[] archiveOfCommonsCompress(final Zip64Mode zip64Mode, final boolean isStream) throws IOException {
        final var file = folder.newFile();
        final var bytes = new ByteArrayOutputStream();
        try (final var out = isStream ? new ZipArchiveOutputStream(bytes) : new ZipArchiveOutputStream(file)) {
            out.setUseZip64(zip64Mode);
            for (final var name : List.of("folder/", "folder/notes.txt", "empty.txt")) {
                out.putArchiveEntry(new ZipArchiveEntry(name));
                if (name.endsWith("notes.txt")) {
                    out.write(TEXT);
                }
                out.closeArchiveEntry();
            }
        }
        return isStream ? bytes.toByteArray() : Files.readAllBytes(file.toPath());
    }

    private static byte[] randomBytes(final int length) {
        final var bytes = new byte[length];
        new Random(1).nextBytes(bytes);
        return bytes;
    }

    private static int crc(final byte[] content) {
        final var crc = new CRC32();
        crc.update(content);
        return (int) crc.getValue();
    }

    private static byte[] ints(final int... values) {
        final var buffer = ByteBuffer.allocate(values.length * Integer.BYTES).order(LITTLE_ENDIAN);
        buffer.asIntBuffer().put(values);
        return buffer.array();
    }

    private static byte[] concat(final byte[]... parts) {
        final var bytes = new ByteArrayOutputStream();
        for (final var part : parts) {
            bytes.writeBytes(part);
        }
        return bytes.toByteArray();
    }

    private static byte[] unicodePath(final String name) {
        return extraField(new UnicodePathExtraField(name, "any".getBytes(UTF_8)));
    }

    private static byte[] zip64(final int size) {
        final var number = new ZipEightByteInteger(size);
        return extraField(new Zip64ExtendedInformationExtraField(number, number));
    }

    private static byte[] extraField(final ZipExtraField field) {
        final var data = field.getLocalFileDataData();
        return ByteBuffer.allocate(4 + data.length).order(LITTLE_ENDIAN)
                .putShort((short) field.getHeaderId().getValue()).putShort((short) data.length).put(data).array();
    }

    private static FileInArchive stored(final String name, final byte[] content) {
        return new FileInArchive(name, 0, STORED, crc(content), content.length, content.length, new byte[0], content);
    }

    private static FileInArchive deflated(final String name, final byte[] content) {
        final var deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        deflater.setInput(content);
        deflater.finish();
        final var output = new byte[content.length + 1024];
        final var data = copyOf(output, deflater.deflate(output));
        deflater.end();
        return new FileInArchive(name, 0, DEFLATED, crc(content), data.length, content.length, new byte[0], data);
    }

    /// A description of a file, which can be used in a local header, in the central directory, or in both, and the data of the file.
    ///
    private record FileInArchive(String name, int flags, int method, int crc, int compressedSize, int size, byte[] extra, byte[] data) {

        FileInArchive with(final byte[] extra) {
            return new FileInArchive(name, flags, method, crc, compressedSize, size, extra, data);
        }

        FileInArchive withSizes(final int compressedSize, final int size) {
            return new FileInArchive(name, flags, method, crc, compressedSize, size, extra, data);
        }

        FileInArchive withData(final byte[] data) {
            return new FileInArchive(name, flags, method, crc, data.length, size, extra, data);
        }

        FileInArchive withoutSizes() {
            return withSizes(0, 0);
        }

        FileInArchive withDescriptor() {
            return new FileInArchive(name, HAS_DESCRIPTOR, method, crc, compressedSize, size, extra, data);
        }

        byte[] descriptor() {
            return ints(0x08074B50, crc, compressedSize, size);
        }

        /// The local header with the data.
        ///
        byte[] localFile() {
            final var nameBytes = name.getBytes(UTF_8);
            final var header = ByteBuffer.allocate(30).order(LITTLE_ENDIAN)
                    .putInt(0x04034B50).putShort((short) 20).putShort((short) flags).putShort((short) method).putInt(0)
                    .putInt(crc).putInt(compressedSize).putInt(size)
                    .putShort((short) nameBytes.length).putShort((short) extra.length);
            return concat(header.array(), nameBytes, extra, data);
        }

        /// The record in the central directory.
        ///
        byte[] record(final int position) {
            final var nameBytes = name.getBytes(UTF_8);
            final var header = ByteBuffer.allocate(46).order(LITTLE_ENDIAN)
                    .putInt(0x02014B50).putShort((short) 20).putShort((short) 20).putShort((short) flags).putShort((short) method).putInt(0)
                    .putInt(crc).putInt(compressedSize).putInt(size)
                    .putShort((short) nameBytes.length).putShort((short) extra.length)
                    .putShort((short) 0).putShort((short) 0).putShort((short) 0).putInt(0).putInt(position);
            return concat(header.array(), nameBytes, extra);
        }

    }

    /// Writes the parts of an archive as they are, even if they contradict each other.
    ///
    private static final class Archive {

        private final ByteArrayOutputStream files = new ByteArrayOutputStream();
        private final ByteArrayOutputStream directory = new ByteArrayOutputStream();
        private int count = 0;

        /// Adds a file with matching descriptions.
        ///
        Archive file(final FileInArchive file) {
            return file.flags == HAS_DESCRIPTOR
                   ? file(file.withoutSizes(), file, file.descriptor())
                   : file(file, file, ints());
        }

        /// Adds a file with a description for the local header, a description for the central directory, and the bytes that follow the data.
        ///
        Archive file(final FileInArchive local, final FileInArchive listed, final byte[] descriptor) {
            directory.writeBytes(listed.record(files.size()));
            count++;
            return add(local.localFile()).add(descriptor);
        }

        /// Adds bytes that the central directory does not list.
        ///
        Archive add(final byte[] bytes) {
            files.writeBytes(bytes);
            return this;
        }

        byte[] bytes() {
            return concat(files.toByteArray(), directory.toByteArray(), end(files.size()));
        }

        private byte[] end(final int directoryPosition) {
            return ByteBuffer.allocate(22).order(LITTLE_ENDIAN)
                    .putInt(0x06054B50).putInt(0).putShort((short) count).putShort((short) count)
                    .putInt(directory.size()).putInt(directoryPosition).putShort((short) 0).array();
        }

    }

}
