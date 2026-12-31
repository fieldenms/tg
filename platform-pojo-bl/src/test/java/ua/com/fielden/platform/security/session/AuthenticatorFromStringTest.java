package ua.com.fielden.platform.security.session;

import org.junit.Test;
import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.security.session.Authenticator.*;

/// Tests of [Authenticator#fromString(String)], whose argument is the value of a cookie, and so may be anything.
///
public class AuthenticatorFromStringTest {

    @Test
    public void authenticator_is_reconstructed_from_its_string_representation() {
        final var authenticator = new Authenticator(mkToken("USER1", "k5v9c1ec8ls5vd6s7v5e4p2q1a", 2), "9D8C7B6A5F4E3D2C1B0A");
        final var reconstructed = fromString(authenticator.toString());
        assertEquals(authenticator, reconstructed);
        assertEquals("USER1", reconstructed.username);
        assertEquals("k5v9c1ec8ls5vd6s7v5e4p2q1a", reconstructed.seriesId);
        assertEquals(2, reconstructed.version);
        assertEquals("9D8C7B6A5F4E3D2C1B0A", reconstructed.hash);
    }

    @Test
    public void invalid_strings_are_rejected() {
        assertInvalid(ERR_EMPTY_STRING_FOR_AN_AUTHENTICATOR, null);
        assertInvalid(ERR_EMPTY_STRING_FOR_AN_AUTHENTICATOR, "");
        assertInvalid(ERR_STRING_IS_NOT_A_VALID_AUTHENTICATOR, "anything");
        assertInvalid(ERR_STRING_IS_NOT_A_VALID_AUTHENTICATOR, "USER1::series::0");
        assertInvalid(ERR_STRING_IS_NOT_A_VALID_AUTHENTICATOR, "USER1::series::0::hash::more");
        assertInvalid(ERR_STRING_IS_NOT_A_VALID_AUTHENTICATOR, "USER1::series::hash::0");
        assertInvalid(ERR_TOKEN_ARGUMENTS_ARE_INVALID, "::series::0::hash");
        assertInvalid(ERR_TOKEN_ARGUMENTS_ARE_INVALID, "USER1::::0::hash");
        assertInvalid(ERR_TOKEN_ARGUMENTS_ARE_INVALID, "USER1::series::-1::hash");
    }

    /// The exception is logged, so neither its message nor its cause may contain a part of the string.
    ///
    private static void assertInvalid(final String expectedMessage, final String string) {
        final var ex = assertThrows(InvalidArgumentException.class, () -> fromString(string));
        assertEquals(expectedMessage, ex.getMessage());
        assertNull(ex.getCause());
    }

}
