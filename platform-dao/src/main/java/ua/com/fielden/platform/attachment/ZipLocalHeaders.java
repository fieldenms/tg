package ua.com.fielden.platform.attachment;

import org.apache.commons.compress.archivers.zip.ExtraFieldUtils;
import org.apache.commons.compress.archivers.zip.UnicodePathExtraField;
import org.apache.commons.compress.archivers.zip.Zip64ExtendedInformationExtraField;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipExtraField;
import org.apache.commons.compress.archivers.zip.ZipFile;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import java.util.zip.ZipException;

import static java.nio.ByteOrder.LITTLE_ENDIAN;
import static java.nio.channels.FileChannel.MapMode.READ_ONLY;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardOpenOption.READ;
import static java.util.zip.ZipEntry.DEFLATED;
import static java.util.zip.ZipEntry.STORED;
import static org.apache.commons.compress.archivers.zip.ZipArchiveEntry.ExtraFieldParsingMode.BEST_EFFORT;

/// The local headers of a ZIP archive.
///
/// A ZIP archive describes each file twice: in a local header, which is followed by the data of the file, and in the central directory at the end of the archive.
/// Some programs extract files by the central directory (e.g., `unzip`), and others read local headers from the beginning of the archive (e.g., `ditto` of macOS).
/// If the descriptions differ, the programs extract different files from the same archive.
///
/// [ZipFile] reads the central directory.
/// This class recognises whether the local headers describe the same files.
///
final class ZipLocalHeaders implements AutoCloseable {

    /// The first bytes of a local header, and of a data descriptor, which follows the data of a file if its size was not known when the local header was written.
    private static final int
            HEADER_SIGNATURE = 0x04034B50,
            DESCRIPTOR_SIGNATURE = 0x08074B50;

    /// The positions in a local header.
    private static final int
            FLAGS = 6,
            METHOD = 8,
            COMPRESSED_SIZE = 18,
            SIZE = 22,
            NAME_LENGTH = 26,
            EXTRA_LENGTH = 28,
            NAME = 30;

    /// The flag of a file that has a data descriptor.
    private static final int HAS_DESCRIPTOR = 1 << 3;

    /// The size in a local header if the actual one is in a ZIP64 extra field.
    private static final long SIZE_IN_ZIP64 = 0xFFFFFFFFL;

    private static final int
            INFLATER_INPUT_LENGTH = 1 << 30,
            INFLATER_OUTPUT_LENGTH = 1 << 16;

    private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT_UNALIGNED.withOrder(LITTLE_ENDIAN);
    private static final ValueLayout.OfShort SHORT = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(LITTLE_ENDIAN);

    private final Arena arena;
    private final MemorySegment archive;

    ZipLocalHeaders(final Path path) throws IOException {
        try (final var channel = FileChannel.open(path, READ)) {
            arena = Arena.ofConfined();
            archive = channel.map(READ_ONLY, 0, channel.size(), arena);
        }
    }

    @Override
    public void close() {
        arena.close();
    }

    /// Returns `true` if the local headers describe the files that are listed in the central directory, and no other files.
    ///
    /// There may be other data before, between and after the files, for example, if an archive extracts itself.
    ///
    /// @param entries  all files that are listed in the central directory, in the order of their positions in the archive
    ///
    boolean match(final List<ZipArchiveEntry> entries) throws ZipException, DataFormatException {
        if (hasHeader(0, positionOf(entries, 0))) {
            return false;
        }
        for (int i = 0; i < entries.size(); i++) {
            final var entry = entries.get(i);
            final var header = headerOf(entry);
            final long next = positionOf(entries, i + 1);
            if (!match(header, entry) ||
                // The data has local headers of its own if the file is a ZIP archive, e.g., a DOCX document.
                // The end of the data is computed only in this case, as this may require its decompression.
                hasHeader(header.dataPosition, next) && hasHeader(endOfData(header, entry, next), next))
            {
                return false;
            }
        }
        return true;
    }

    /// Returns all names that a file has in the archive.
    ///
    /// Each description has a name, and may have another one for programs that support Unicode.
    /// It depends on the program which of them the extracted file gets.
    ///
    Set<String> namesOf(final ZipArchiveEntry entry) throws ZipException {
        final var names = new LinkedHashSet<String>();
        names.add(new String(entry.getRawName(), UTF_8));
        addUnicodeNames(entry.getExtraFields(), names);
        final var header = headerOf(entry);
        names.add(new String(header.name, UTF_8));
        addUnicodeNames(header.extraFields, names);
        return names;
    }

    private static void addUnicodeNames(final ZipExtraField[] extraFields, final Set<String> names) {
        for (final var extraField : extraFields) {
            if (extraField instanceof UnicodePathExtraField path && path.getUnicodeName() != null) {
                names.add(new String(path.getUnicodeName(), UTF_8));
            }
        }
    }

    private long positionOf(final List<ZipArchiveEntry> entries, final int index) {
        return index < entries.size() ? entries.get(index).getLocalHeaderOffset() : archive.byteSize();
    }

    private boolean hasHeader(final long from, final long to) {
        for (long i = from; i <= to - Integer.BYTES; i++) {
            if (archive.get(INT, i) == HEADER_SIGNATURE) {
                return true;
            }
        }
        return false;
    }

    /// Compares the descriptions of the data.
    /// If they differ, some programs would extract other content than the one that is inspected.
    ///
    private boolean match(final Header header, final ZipArchiveEntry entry) {
        return header.method == entry.getMethod() &&
               (header.hasSizeInDescriptor()
                ? hasDescriptor(header.dataPosition + entry.getCompressedSize(), entry.getCompressedSize(), (int) entry.getCrc())
                : header.compressedSize == entry.getCompressedSize() && (header.method != STORED || header.size == header.compressedSize));
    }

    /// Recognises a data descriptor at a position, whether or not it starts with the signature, which is optional.
    /// The sizes in a descriptor have either 4 or 8 bytes, so only the lower 4 bytes are compared.
    ///
    private boolean hasDescriptor(final long position, final long compressedSize, final int crc) {
        final long start = archive.get(INT, position) == DESCRIPTOR_SIGNATURE ? position + Integer.BYTES : position;
        return archive.get(INT, start) == crc && archive.get(INT, start + Integer.BYTES) == (int) compressedSize;
    }

    /// Returns the position where the data of a file ends for a program that reads the archive from its beginning.
    ///
    private long endOfData(final Header header, final ZipArchiveEntry entry, final long next) throws DataFormatException {
        if (header.method == DEFLATED) {
            return endOfDeflatedData(header.dataPosition, next);
        }
        final long end = header.dataPosition + entry.getCompressedSize();
        if (header.hasSizeInDescriptor()) {
            // Such a program looks for a descriptor with the size of the data in front of it.
            for (long i = header.dataPosition; i < end; i++) {
                if (archive.get(INT, i) == DESCRIPTOR_SIGNATURE && archive.get(INT, i + 2 * Integer.BYTES) == (int) (i - header.dataPosition)) {
                    return i;
                }
            }
        }
        return end;
    }

    private long endOfDeflatedData(final long from, final long to) throws DataFormatException {
        final var inflater = new Inflater(true);
        try {
            final var output = new byte[INFLATER_OUTPUT_LENGTH];
            long position = from;
            while (!inflater.finished()) {
                if (inflater.needsInput()) {
                    if (position == to) {
                        return to;
                    }
                    final long length = Math.min(to - position, INFLATER_INPUT_LENGTH);
                    inflater.setInput(archive.asSlice(position, length).asByteBuffer());
                    position += length;
                }
                inflater.inflate(output);
            }
            return from + inflater.getBytesRead();
        } finally {
            inflater.end();
        }
    }

    private Header headerOf(final ZipArchiveEntry entry) throws ZipException {
        final long position = entry.getLocalHeaderOffset();
        if (archive.get(INT, position) != HEADER_SIGNATURE) {
            throw new ZipException("There is no local header at [%s].".formatted(position));
        }
        final int nameLength = unsignedShort(position + NAME_LENGTH);
        final int extraLength = unsignedShort(position + EXTRA_LENGTH);
        final var extraFields = ExtraFieldUtils.parse(bytes(position + NAME + nameLength, extraLength), true, BEST_EFFORT);

        long compressedSize = unsignedInt(position + COMPRESSED_SIZE);
        long size = unsignedInt(position + SIZE);
        for (final var extraField : extraFields) {
            if (extraField instanceof Zip64ExtendedInformationExtraField zip64 && compressedSize == SIZE_IN_ZIP64 && size == SIZE_IN_ZIP64) {
                compressedSize = zip64.getCompressedSize().getLongValue();
                size = zip64.getSize().getLongValue();
            }
        }
        return new Header(unsignedShort(position + FLAGS),
                          unsignedShort(position + METHOD),
                          compressedSize,
                          size,
                          bytes(position + NAME, nameLength),
                          extraFields,
                          position + NAME + nameLength + extraLength);
    }

    private int unsignedShort(final long position) {
        return Short.toUnsignedInt(archive.get(SHORT, position));
    }

    private long unsignedInt(final long position) {
        return Integer.toUnsignedLong(archive.get(INT, position));
    }

    private byte[] bytes(final long position, final int length) {
        return archive.asSlice(position, length).toArray(ValueLayout.JAVA_BYTE);
    }

    private record Header(int flags, int method, long compressedSize, long size, byte[] name, ZipExtraField[] extraFields, long dataPosition) {

        /// Some programs write a data descriptor, but also the sizes in the local header.
        ///
        boolean hasSizeInDescriptor() {
            return (flags & HAS_DESCRIPTOR) != 0 && compressedSize == 0;
        }

    }

}
