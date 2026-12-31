package ua.com.fielden.platform.attachment;

import com.google.common.base.Ticker;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;

import static org.junit.Assert.*;

public class InspectionTimeTest {

    /// The time of a ticker is arbitrary, and may even become negative.
    private static final long START = Long.MAX_VALUE - 5;

    private long now = START;

    private final Ticker ticker = new Ticker() {
        @Override
        public long read() {
            return now;
        }
    };

    private final IllegalStateException error = new IllegalStateException("The time is over.");

    @Test
    public void stream_can_be_read_until_the_time_is_over() throws IOException {
        final var stream = new InspectionTime(ticker, Duration.ofNanos(10), () -> error).limit(new ByteArrayInputStream(new byte[] {1, 2, 3, 4}));
        final var bytes = new byte[2];
        assertEquals(1, stream.read());
        now = START + 10;
        assertEquals(2, stream.read(bytes));
        assertArrayEquals(new byte[] {2, 3}, bytes);

        now = START + 11;
        assertSame(error, assertThrows(IllegalStateException.class, stream::read));
        assertSame(error, assertThrows(IllegalStateException.class, () -> stream.read(bytes)));
    }

    @Test
    public void all_streams_share_the_time() {
        final var time = new InspectionTime(ticker, Duration.ofNanos(10), () -> error);
        now = START + 11;
        final var stream = time.limit(new ByteArrayInputStream(new byte[] {1}));
        assertSame(error, assertThrows(IllegalStateException.class, stream::read));
    }

}
