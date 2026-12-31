package ua.com.fielden.platform.cypher;

import org.junit.Test;

import java.security.SignatureException;

import static org.junit.Assert.*;

public class SessionIdentifierGeneratorTest {

    private static final String
            KEY = "A hashing key for tests.",
            DATA = "USER::2uhnc4bbhiu9ovmgk3o8u6ga5v::0";

    private final SessionIdentifierGenerator crypto = new SessionIdentifierGenerator();

    @Test
    public void hash_code_calculated_for_the_data_with_the_key_is_verified() throws SignatureException {
        final String hmac = crypto.calculateRFC2104HMAC(DATA, KEY);

        assertTrue(crypto.verifyRFC2104HMAC(DATA, KEY, hmac));
    }

    @Test
    public void hash_code_calculated_for_other_data_or_with_another_key_is_not_verified() throws SignatureException {
        final String hmac = crypto.calculateRFC2104HMAC(DATA, KEY);

        assertFalse(crypto.verifyRFC2104HMAC(DATA + "1", KEY, hmac));
        assertFalse(crypto.verifyRFC2104HMAC(DATA, KEY + "1", hmac));
    }

    @Test
    public void hash_code_is_matched_exactly() throws SignatureException {
        final String hmac = crypto.calculateRFC2104HMAC(DATA, KEY);
        final String hmacInOtherCase = hmac.equals(hmac.toLowerCase()) ? hmac.toUpperCase() : hmac.toLowerCase();
        assertNotEquals(hmac, hmacInOtherCase);

        assertFalse(crypto.verifyRFC2104HMAC(DATA, KEY, hmacInOtherCase));
        assertFalse(crypto.verifyRFC2104HMAC(DATA, KEY, hmac.substring(0, hmac.length() - 1)));
        assertFalse(crypto.verifyRFC2104HMAC(DATA, KEY, hmac + "0"));
        assertFalse(crypto.verifyRFC2104HMAC(DATA, KEY, " " + hmac));
        assertFalse(crypto.verifyRFC2104HMAC(DATA, KEY, ""));
    }

    @Test
    public void missing_hash_code_is_not_verified() throws SignatureException {
        assertFalse(crypto.verifyRFC2104HMAC(DATA, KEY, null));
    }

    @Test
    public void data_or_key_that_is_null_cannot_be_used_to_verify_a_hash_code() throws SignatureException {
        final String hmac = crypto.calculateRFC2104HMAC(DATA, KEY);

        assertThrows(SignatureException.class, () -> crypto.verifyRFC2104HMAC(null, KEY, hmac));
        assertThrows(SignatureException.class, () -> crypto.verifyRFC2104HMAC(DATA, null, hmac));
    }

    @Test
    public void hash_code_that_differs_in_one_character_at_any_position_is_not_verified() throws SignatureException {
        final String hmac = crypto.calculateRFC2104HMAC(DATA, KEY);

        for (int i = 0; i < hmac.length(); i++) {
            final char other = hmac.charAt(i) == '0' ? '1' : '0';
            final String altered = hmac.substring(0, i) + other + hmac.substring(i + 1);
            assertFalse("Altered at position %s.".formatted(i), crypto.verifyRFC2104HMAC(DATA, KEY, altered));
        }
    }

}
