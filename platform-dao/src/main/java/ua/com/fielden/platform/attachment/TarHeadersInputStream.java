package ua.com.fielden.platform.attachment;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarUtils;

import java.io.IOException;
import java.io.InputStream;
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
final class TarHeadersInputStream extends TarArchiveInputStream {

    /// The position of the type in a header.
    private static final int TYPE = 156;

    /// The headers that have been read for the current entry.
    private boolean hasPaxHeader, hasLongName, hasHeader;
    private String nameInHeader;

    TarHeadersInputStream(final InputStream stream) {
        super(stream);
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

    /// This method is called with each header.
    ///
    @Override
    protected boolean isEOFRecord(final byte[] header) {
        final boolean isEnd = super.isEOFRecord(header);
        if (!isEnd) {
            onHeader(header);
        }
        return isEnd;
    }

    private void onHeader(final byte[] header) {
        if (hasHeader) {
            hasPaxHeader = hasLongName = hasHeader = false;
        }
        switch (header[TYPE]) {
            case LF_PAX_EXTENDED_HEADER_LC, LF_PAX_EXTENDED_HEADER_UC -> {
                assertFirst(!hasPaxHeader);
                hasPaxHeader = true;
            }
            case LF_GNUTYPE_LONGNAME -> {
                assertFirst(!hasLongName);
                hasLongName = true;
            }
            case LF_PAX_GLOBAL_EXTENDED_HEADER, LF_GNUTYPE_LONGLINK -> {}
            default -> {
                hasHeader = true;
                nameInHeader = TarUtils.parseName(header, 0, NAMELEN);
            }
        }
    }

    /// A file has at most one extended header of each kind.
    /// If there are more, programs differ in whether they use the first or the last.
    ///
    private static void assertFirst(final boolean isFirst) {
        if (!isFirst) {
            throw new UncheckedIOException(new IOException("A file in the TAR archive has several extended headers of the same kind."));
        }
    }

}
