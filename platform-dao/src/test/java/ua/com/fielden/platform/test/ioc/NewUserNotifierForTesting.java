package ua.com.fielden.platform.test.ioc;

import ua.com.fielden.platform.security.user.INewUserNotifier;
import ua.com.fielden.platform.security.user.PasswordResetUuid;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/// A notifier that keeps the latest password reset UUID of each notified user instead of sending it by email.
/// Tests obtain it from here, as only the hash of a UUID is stored.
///
public class NewUserNotifierForTesting implements INewUserNotifier {

    private final Map<String, PasswordResetUuid> resetUuids = new ConcurrentHashMap<>();

    @Override
    public void notify(final PasswordResetUuid resetUuid) {
        resetUuids.put(resetUuid.secret().getKey().getKey(), resetUuid);
    }

    /// Returns the password reset UUID that the user with `username` was notified of most recently, or an empty value if they were not notified.
    ///
    public Optional<PasswordResetUuid> resetUuidOf(final String username) {
        return Optional.ofNullable(resetUuids.get(username));
    }

}
