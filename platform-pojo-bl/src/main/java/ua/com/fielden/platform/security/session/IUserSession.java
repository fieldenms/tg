package ua.com.fielden.platform.security.session;

import jakarta.annotation.Nullable;
import ua.com.fielden.platform.companion.ISaveWithFetch;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.security.user.User;

import java.util.Date;
import java.util.Optional;

/// Companion object for entity [UserSession].
///
/// A session that was started by Single Sign-On (SSO) has a session identifier ([UserSession#getSid()]), and a session without one is a password session.
/// [ISsoSessionController] documents what a session identifier must be, and when the platform calls the controller for the sessions that have one.
/// Of the operations that remove sessions, only [#clearAllWithSid(String)] calls the controller.
///
public interface IUserSession extends IEntityDao<UserSession>, ISaveWithFetch<UserSession> {

    /// Constructs an updated session for `user`, but only if `authenticator` is valid for `user` and associated with one of the active user sessions.
    ///
    /// The process of authenticator validation includes hash verification, expirations and user association checks.
    ///
    /// An empty result is returned if the authenticator does not pass validation.
    /// If a stale user session was discovered as part of the validation process, it gets deleted.
    ///
    /// A non-empty result contains an updated user session with a new authenticator.
    ///
    /// Authenticator/session pairs get cached for a short period of time (e.g. 2 minutes) for performance reasons.
    /// All cached values are considered valid.
    /// Cache hits return the same results without re-generation.
    ///
    /// The session that was replaced with a new one remains valid until the new authenticator is used, as a browser may receive it late (e.g., with the response to a long-running request), or not at all.
    /// Once the new authenticator is used, the replaced one is accepted for a few more minutes, for requests that were made earlier.
    /// The result for such requests is the replaced session with the presented authenticator, as they do not need a new one.
    /// Requests made with the same authenticator may each receive a new one, and the browser may use any of these: using a successor of one of them ends all of them in this way.
    ///
    /// All sessions of the user are cleared in case of a suspected authenticator theft:
    ///
    /// - The replaced authenticator, or one that was issued with the same predecessor, is presented after those few minutes.
    ///   The browser has moved on to a later one, so two parties have had the same authenticator.
    /// - The authenticator is genuine, but there is no session for it, and `shouldConsiderTheftScenario` is `true`.
    ///   This is a weak sign of theft, as sessions are also ended by the user, e.g., all of them by resetting the password.
    ///
    /// The result is empty in these cases, even if the sessions could not be cleared, which is attempted several times, and logged as an error if it fails.
    ///
    /// @param shouldConsiderTheftScenario  if `true`, a missing session is treated as authenticator theft
    /// @param skipRegeneration  if `true`, a new authenticator will NOT be generated to replace the current one;
    ///                          if `false`, regeneration may take place, depending on whether values are cached
    ///
    Optional<UserSession> currentSession(User user, String authenticator, boolean shouldConsiderTheftScenario, boolean skipRegeneration);

    /// The same as [IUserSession#currentSession(User, String, boolean, boolean)] with argument `shouldConsiderTheftScenario` set to `true`.
    ///
    /// @param skipRegeneration  if `true`, a new authenticator will NOT be generated to replace the current one;
    ///                          if `false`, regeneration may take place, depending on whether values are cached
    ///
    Optional<UserSession> currentSession(User user, String authenticator, boolean skipRegeneration);

    /// Determines whether `authenticator`, which was obtained for a request with [#currentSession(User, String, boolean, boolean)], should still be sent to the browser once the request has been processed.
    ///
    /// Processing may take long, and the browser may meanwhile receive a later authenticator, log out, or log in again.
    /// The result is `false` in such cases, as well as if the session has expired: the browser is then to keep the authenticator that it has.
    ///
    /// The authenticator must be one that was issued by this companion, as it is not verified.
    ///
    boolean isCurrent(String authenticator);

    /// This method creates and persists a new session for `user`.
    /// It is assumed that the user was explicitly authenticated by the system before this call, and that a new user session
    /// can always be created for the user.
    ///
    /// The returned user session contains a new authenticator that should be associated with a response to the user's request.
    /// This establishes server trust for future user requests.
    ///
    /// @param isDeviceTrusted  indicates whether the session is being established from trusted or untrusted devices.
    ///                         This provides hints to the system when establishing long- or short-lived sessions.
    /// @param sid  the session identifier for a session that is started by SSO, which must be unique to the session and unguessable (see [ISsoSessionController]);
    ///             `null` for a password session
    ///
    UserSession newSession(User user, boolean isDeviceTrusted, @Nullable String sid);

    /// Generates cryptographically strong series that is used as session id.
    ///
    String genSeriesId();

    /// Creates a session authenticator.
    ///
    Authenticator mkAuthenticator(User user, String seriesId, long version, Date expiryTime);

    /// Invalidates the specified user session, and the one that was replaced with it, if any.
    ///
    void clearSession(UserSession session);
    
    /// Deletes all sessions associated with `user`.
    /// Having no current sessions forces the user to log in explicitly.
    /// This method should be used only when a security threat is suspected or a user account needs to be disabled.
    ///
    /// @return the number of removed sessions
    ///
    int clearAll(User user);

    /// Clears all sessions that are associated with untrusted devices for `user`.
    ///
    void clearUntrusted(User user);

    /// Clears all expired sessions for `user`, except those that are still needed to recognise a stolen authenticator:
    /// sessions that were replaced, and whose successors may not have expired yet.
    ///
    void clearExpired(User user);

    /// Removes all sessions for all users.
    ///
    void clearAll();

    /// Clears all sessions that are associated with untrusted devices for all users.
    ///
    void clearUntrusted();

    /// Clears all expired sessions for all users, with the same exception as [#clearExpired(User)].
    ///
    void clearExpired();
    
    /// Clears all sessions that match `sid`, both persisted and cached.
    /// The SSO session identified by `sid` is invalidated first ([ISsoSessionController#invalidate(String)]), whether or not any session matches.
    /// Nothing is done for `sid` that is `null` or empty.
    ///
    /// Cached sessions are cleared even if clearing persisted sessions ends with an exception, which then propagates.
    /// A session is valid as long as either its persisted or cached copy exists.
    ///
    /// @return the number of deleted persisted sessions matching `sid`
    ///
    int clearAllWithSid(@Nullable String sid);

}
