package ua.com.fielden.platform.attachment;

import com.google.common.base.Ticker;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.function.Supplier;

/// The time that the inspection of an archive may take.
///
/// A small archive can have content that takes a long time to extract, or to recognise.
/// For example, a file in it may look like a document of a type that is based on ZIP (e.g., DOCX), which is extracted to recognise its type.
/// It is not known in advance how much data there is, so the inspection is stopped once the time is over.
///
final class InspectionTime {

    private final Ticker ticker;
    private final long start;
    private final long limit;
    private final Supplier<? extends RuntimeException> error;

    /// @param error  provides an exception to throw once the time is over;
    ///               it should not be an [IOException], which libraries that read a stream may handle as the end of incomplete data
    ///
    InspectionTime(final Ticker ticker, final Duration limit, final Supplier<? extends RuntimeException> error) {
        this.ticker = ticker;
        this.start = ticker.read();
        this.limit = limit.toNanos();
        this.error = error;
    }

    /// Returns a stream with the same data, which can be read until the time is over.
    ///
    /// If `stream` is buffered, the result should be used instead of it, rather than be buffered itself, for the time to be checked each time when data is read.
    ///
    InputStream limit(final InputStream stream) {
        return new FilterInputStream(stream) {
            @Override
            public int read() throws IOException {
                assertNotOver();
                return super.read();
            }

            @Override
            public int read(final byte[] bytes, final int offset, final int length) throws IOException {
                assertNotOver();
                return super.read(bytes, offset, length);
            }
        };
    }

    private void assertNotOver() {
        if (ticker.read() - start > limit) {
            throw error.get();
        }
    }

}
