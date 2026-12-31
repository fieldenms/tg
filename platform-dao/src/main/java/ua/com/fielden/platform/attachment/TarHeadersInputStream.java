package ua.com.fielden.platform.attachment;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarUtils;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.apache.commons.compress.archivers.tar.TarConstants.*;

/// Reads a TAR archive, and recognises all names of its files.
///
/// Each file has a header with its name.
/// Extended headers may precede it, for example, if the name is too long for the header itself.
/// If the names differ, it depends on the program which of them the extracted file gets.
///
/// Headers are kept in memory, so their length is limited.
///
final class TarHeadersInputStream extends TarArchiveInputStream {

    /// The maximum length of all headers of a file, in bytes.
    static final int MAX_HEADERS_LENGTH = 1 << 20;

    /// The position of the type in a header.
    private static final int TYPE = 156;

    private final HeadersLimit limit;

    /// The extended headers that have been read for the current entry.
    private boolean hasPaxHeader, hasLongName, hasLongLink;
    /// A global header applies to all files that follow, so there is one for the whole archive.
    private boolean hasGlobalHeader;
    private String nameInHeader;

    /// Indicates whether the next record is either a header or the end of the archive.
    private boolean isHeaderExpected;

    TarHeadersInputStream(final InputStream stream) {
        this(new HeadersLimit(stream));
    }

    private TarHeadersInputStream(final HeadersLimit limit) {
        super(limit);
        this.limit = limit;
    }

    /// The superclass calls this method also for the header that follows an extended one.
    ///
    @Override
    public TarArchiveEntry getNextEntry() throws IOException {
        if (limit.isActive) {
            isHeaderExpected = true;
            return super.getNextEntry();
        }
        skipContent();
        hasPaxHeader = hasLongName = hasLongLink = false;
        limit.start();
        try {
            isHeaderExpected = true;
            return super.getNextEntry();
        } finally {
            limit.stop();
        }
    }

    /// Skips the rest of the current file, which would otherwise be taken for a part of the headers of the next one.
    ///
    private void skipContent() throws IOException {
        if (getCurrentEntry() != null) {
            transferTo(OutputStream.nullOutputStream());
        }
    }

    /// Returns all names that the current entry has in the archive.
    ///
    Set<String> namesOf(final TarArchiveEntry entry) {
        final var names = new LinkedHashSet<String>();
        names.add(entry.getName());
        // A name that is too long is cut in the header, possibly in the middle of the extension, which would state another type.
        final boolean isCut = (hasPaxHeader || hasLongName) && nameInHeader.length() >= NAMELEN - 1;
        if (!isCut) {
            names.add(nameInHeader);
        }
        return names;
    }

    /// This method is called with each header, and also with the following records, which are not supported unless they are empty:
    ///
    /// - The one after the empty record at the end of the archive.
    ///   Some programs continue to extract files if it is not empty too.
    /// - A continuation of the header of a sparse file, which `tar -S` creates.
    ///   The superclass reads it twice if the file also has extended headers, and takes other data for the files that follow.
    ///
    @Override
    protected boolean isEOFRecord(final byte[] record) {
        final boolean isEnd = super.isEOFRecord(record);
        if (!isEnd) {
            if (!isHeaderExpected) {
                throw invalidArchive("The TAR archive has an unsupported record.");
            }
            onHeader(record);
        }
        isHeaderExpected = false;
        return isEnd;
    }

    private void onHeader(final byte[] header) {
        switch (header[TYPE]) {
            case LF_PAX_EXTENDED_HEADER_LC, LF_PAX_EXTENDED_HEADER_UC -> {
                assertFirst(!hasPaxHeader);
                hasPaxHeader = true;
            }
            case LF_GNUTYPE_LONGNAME -> {
                assertFirst(!hasLongName);
                hasLongName = true;
            }
            case LF_GNUTYPE_LONGLINK -> {
                assertFirst(!hasLongLink);
                hasLongLink = true;
            }
            case LF_PAX_GLOBAL_EXTENDED_HEADER -> {
                assertFirst(!hasGlobalHeader);
                hasGlobalHeader = true;
            }
            default -> nameInHeader = TarUtils.parseName(header, 0, NAMELEN);
        }
    }

    /// A file has at most one extended header of each kind.
    /// If there are more, programs differ in whether they use the first or the last.
    ///
    private static void assertFirst(final boolean isFirst) {
        if (!isFirst) {
            throw invalidArchive("A file in the TAR archive has several extended headers of the same kind.");
        }
    }

    private static UncheckedIOException invalidArchive(final String message) {
        return new UncheckedIOException(new IOException(message));
    }

    /// Limits the length of the data that is read while headers are.
    ///
    private static final class HeadersLimit extends FilterInputStream {

        private boolean isActive;
        private int remaining;

        HeadersLimit(final InputStream stream) {
            super(stream);
        }

        void start() {
            isActive = true;
            remaining = MAX_HEADERS_LENGTH;
        }

        void stop() {
            isActive = false;
        }

        @Override
        public int read() throws IOException {
            final int b = super.read();
            onRead(1);
            return b;
        }

        @Override
        public int read(final byte[] bytes, final int offset, final int length) throws IOException {
            final int count = super.read(bytes, offset, length);
            onRead(count);
            return count;
        }

        private void onRead(final int count) {
            if (isActive) {
                remaining -= count;
                if (remaining < 0) {
                    throw invalidArchive("The headers of a file in the TAR archive are too long.");
                }
            }
        }

    }

}
