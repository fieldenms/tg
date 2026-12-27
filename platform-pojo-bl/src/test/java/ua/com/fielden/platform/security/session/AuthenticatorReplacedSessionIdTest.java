package ua.com.fielden.platform.security.session;

import org.junit.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static ua.com.fielden.platform.security.session.Authenticator.*;

public class AuthenticatorReplacedSessionIdTest {

    private static final String UNIQUE_ID = "5f2c1c7b9a3e4d6f8a0b1c2d3e";

    private static Authenticator authenticator(final String seriesId) {
        // As received with a request.
        return fromString(new Authenticator(mkToken("USER1", seriesId, 0), "9D8C7B6A5F4E3D2C1B0A99887766554433221100").toString());
    }

    @Test
    public void authenticator_of_a_session_that_replaced_another_one_has_its_id() {
        assertEquals(Optional.of(5L), authenticator(mkSeriesId(UNIQUE_ID, 5L)).replacedSessionId());
        assertEquals(Optional.of(Long.MAX_VALUE), authenticator(mkSeriesId(UNIQUE_ID, Long.MAX_VALUE)).replacedSessionId());
    }

    @Test
    public void authenticator_of_a_session_that_replaced_a_represented_one_has_the_ids_of_both() {
        final var authenticator = authenticator(mkSeriesId(UNIQUE_ID, 5L, 3L));
        assertEquals(Optional.of(3L), authenticator.replacedSessionId());
        assertEquals(Set.of(3L, 5L), authenticator.replacedSessionIds());
        assertEquals(Set.of(5L), authenticator(mkSeriesId(UNIQUE_ID, 5L)).replacedSessionIds());
    }

    @Test
    public void authenticator_of_a_session_that_did_not_replace_another_one_has_no_id() {
        assertEquals(Optional.empty(), authenticator(UNIQUE_ID).replacedSessionId());
        assertEquals(Set.of(), authenticator(UNIQUE_ID).replacedSessionIds());
        assertEquals(UNIQUE_ID, mkSeriesId(UNIQUE_ID));
    }

    @Test
    public void series_id_of_a_session_that_replaced_another_one_depends_on_both() {
        assertNotEquals(mkSeriesId(UNIQUE_ID, 5L), mkSeriesId(UNIQUE_ID, 6L));
        assertNotEquals(mkSeriesId(UNIQUE_ID, 5L), mkSeriesId(UNIQUE_ID + "0", 5L));
    }

}
