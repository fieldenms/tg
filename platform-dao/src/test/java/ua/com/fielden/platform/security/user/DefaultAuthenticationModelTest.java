package ua.com.fielden.platform.security.user;

import org.junit.Test;
import ua.com.fielden.platform.basic.config.IApplicationSettings;
import ua.com.fielden.platform.basic.config.IApplicationSettings.AuthMode;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.exceptions.PasswordHasherBusyException;
import ua.com.fielden.platform.security.user.impl.DefaultAuthenticationModel;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.user.UserInSsoModeTestCase;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/// Tests for authentication of users with a password by [DefaultAuthenticationModel].
///
public class DefaultAuthenticationModelTest extends AbstractDaoTestCase {

    private static final String
            PASSWORD = "correct horse battery staple",
            // The hash of PASSWORD with SALT, as earlier versions of the platform computed it: PBKDF2 with HMAC-SHA256 and 100,000 iterations.
            SALT = "2uhnc4bbhiu9ovmgk3o8u6ga5v",
            PBKDF2_HASH = "5D85DE29515B891134ACB243AFE0C7231DCC5855243202605579970E8CCC84FC";

    private final IUser co$User = co$(User.class);
    private final UserSecretCo co$UserSecret = co$(UserSecret.class);
    private final IAuthenticationModel authenticationModel = getInstance(DefaultAuthenticationModel.class);

    @Test
    public void user_is_authenticated_with_their_password() {
        final UserSecret secret = co$User.resetPasswd(co$User.findUser("USER1"), PASSWORD);
        assertTrue(secret.getPassword(), secret.getPassword().startsWith("$argon2id$v=19$"));

        final Result result = authenticationModel.authenticate("USER1", PASSWORD);
        assertTrue(result.isSuccessful());
        assertEquals("USER1", result.getInstance(User.class).getKey());
        assertTrue(authenticationModel.authenticate("user1", PASSWORD).isSuccessful());
    }

    @Test
    public void user_is_not_authenticated_with_another_password() {
        co$User.resetPasswd(co$User.findUser("USER1"), PASSWORD);
        co$User.resetPasswd(co$User.findUser("USER2"), PASSWORD + " of USER2");

        assertFalse(authenticationModel.authenticate("USER1", PASSWORD + " of USER2").isSuccessful());
        assertFalse(authenticationModel.authenticate("USER1", "").isSuccessful());
    }

    /// Deactivating a user removes their password, so an inactive user has one only if it was set after that, e.g., by a password reset that was in progress.
    ///
    @Test
    public void inactive_user_is_not_authenticated_even_if_they_have_a_password() {
        co$User.save(co$User.findUser("USER1").setActive(false));
        final UserSecret secret = co$User.resetPasswd(co$User.findUser("USER1"), PASSWORD);
        assertTrue("Invalid initial conditions: the password should be correct.", co$UserSecret.verifyPasswd(PASSWORD, secret));

        assertFalse(authenticationModel.authenticate("USER1", PASSWORD).isSuccessful());

        co$User.save(co$User.findUser("USER1").setActive(true));
        assertTrue(authenticationModel.authenticate("USER1", PASSWORD).isSuccessful());
    }

    /// A user can be restricted to SSO in the RSO authentication mode if they were saved while the application was in the SSO mode.
    /// The rule for the SSO mode is covered by [UserInSsoModeTestCase].
    ///
    @Test
    public void restriction_of_a_user_to_SSO_is_ignored_in_the_RSO_authentication_mode() {
        assertEquals("Invalid initial conditions for this test.", AuthMode.RSO, getInstance(IApplicationSettings.class).authMode());
        assertTrue(co$User.save(co$User.findByKey("USER1").setSsoOnly(true)).isSsoOnly());
        co$User.resetPasswd(co$User.findUser("USER1"), PASSWORD);

        assertTrue(authenticationModel.authenticate("USER1", PASSWORD).isSuccessful());
    }

    @Test
    public void user_whose_password_was_hashed_by_an_earlier_version_is_authenticated_only_after_resetting_it() {
        final UserSecret secret = co$UserSecret.findByUsername("USER1").orElseThrow();
        co$UserSecret.save(secret.setSalt(SALT).setPassword(PBKDF2_HASH));
        assertFalse(authenticationModel.authenticate("USER1", PASSWORD).isSuccessful());

        co$User.resetPasswd(co$User.findUser("USER1"), PASSWORD);
        assertTrue(authenticationModel.authenticate("USER1", PASSWORD).isSuccessful());
    }

    /// Otherwise, response times would disclose which usernames exist, and which users have a password.
    ///
    @Test
    public void each_attempt_hashes_the_presented_password_once_whether_or_not_there_is_a_user_with_a_password() {
        co$User.resetPasswd(co$User.findUser("USER1"), PASSWORD);
        assertNull("Invalid initial conditions: USER2 should have no password.", co$UserSecret.findByUsername("USER2").orElseThrow().getPassword());

        final var calls = new ArrayList<String>();
        final var model = authenticationModelWith((name, call) -> {
            if (name.equals("hashPasswd") || name.equals("verifyPasswd")) {
                calls.add(name);
            }
            return call.perform();
        });
        assertTrue(model.authenticate("USER1", PASSWORD).isSuccessful());
        assertFalse(model.authenticate("USER1", "another password").isSuccessful());
        assertFalse(model.authenticate("USER2", PASSWORD).isSuccessful());
        assertFalse(model.authenticate("UNKNOWN", PASSWORD).isSuccessful());
        assertEquals(List.of("verifyPasswd", "verifyPasswd", "verifyPasswd", "hashPasswd"), calls);
    }

    @Test
    public void attempt_with_credentials_that_could_not_be_checked_is_not_reported_as_unsuccessful() {
        final var model = authenticationModelWith((name, call) -> {
            if (name.equals("hashPasswd") || name.equals("verifyPasswd")) {
                throw new PasswordHasherBusyException("Busy.");
            }
            return call.perform();
        });
        assertThrows(PasswordHasherBusyException.class, () -> model.authenticate("USER1", PASSWORD));
        assertThrows(PasswordHasherBusyException.class, () -> model.authenticate("UNKNOWN", PASSWORD));
    }

    /// Creates an authentication model, whose calls to the companion of [UserSecret] pass through `interceptor`.
    ///
    private IAuthenticationModel authenticationModelWith(final Interceptor interceptor) {
        final UserSecretCo coUserSecret = co(UserSecret.class);
        final var intercepted = (UserSecretCo) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {UserSecretCo.class}, (_, method, args) -> interceptor.intercept(method.getName(), () -> {
            try {
                return method.invoke(coUserSecret, args);
            } catch (final InvocationTargetException ex) {
                throw ex.getCause();
            }
        }));
        final var coFinder = (ICompanionObjectFinder) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {ICompanionObjectFinder.class}, (_, _, _) -> intercepted);
        return new DefaultAuthenticationModel(coFinder, getInstance(IApplicationSettings.class));
    }

    private interface Interceptor {
        Object intercept(String method, Call call) throws Throwable;
    }

    private interface Call {
        Object perform() throws Throwable;
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        // New active users have a secret with a password reset UUID, but without a password.
        save(new_(User.class, "USER1").setBase(true).setEmail("USER1@company.com").setActive(true));
        save(new_(User.class, "USER2").setBase(true).setEmail("USER2@company.com").setActive(true));
    }

}
