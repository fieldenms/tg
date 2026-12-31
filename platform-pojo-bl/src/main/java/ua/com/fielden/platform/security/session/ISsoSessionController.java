package ua.com.fielden.platform.security.session;

import com.google.inject.ImplementedBy;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.user.User;

import java.util.Objects;
import java.util.Optional;


/// A contract for integrating Single Sign-On (SSO) with an OpenID Connect Provider into the life cycle of application sessions.
/// It is implemented by TG-based applications, or by libraries for them, and is called by the platform.
/// The default implementation does nothing.
///
/// Some terms:
/// * OP – OpenID Connect Provider;
/// * RP – Relying Party, which is the application;
/// * an application session – a [UserSession];
/// * an SSO session – what an implementation keeps for a session identifier, tokens in particular.
///
/// ### Session identifiers
///
/// An application session that was started by SSO has a session identifier ([UserSession#getSid()]),
/// which an implementation supplies when it creates the session ([IUserSession#newSession(User, boolean, String)]).
/// An application session without a session identifier is a password session, for which the platform does not call this controller.
///
/// A session identifier serves three purposes:
/// * it marks an application session as one started by SSO, which is confirmed with the OP by [#refresh(String)];
/// * it is the key by which an implementation keeps the SSO session;
/// * it identifies the application sessions to end in a front-channel logout request of the OP, `/logout?sid=...`, which is not authenticated, as it is the OP that makes it.
///
/// Hence, a session identifier must be unique to a session and unguessable.
/// Claim `sid` of an ID token is such an identifier.
/// The claim is optional, and where the OP provides none, an implementation generates a random identifier when the session is established.
/// An identifier of a person, such as claim `sub`, is unsuitable: all sessions of that person would share it, and anyone who knows it could end them.
///
/// A generated identifier never has to be part of a request.
/// When a user logs out in the application, the platform identifies the application session by its authenticator, and reads the session identifier from that session.
/// Parameter `sid` of `/logout` is used by the OP only, with identifiers that it issued.
///
/// Logout that is initiated by the OP requires an OP that issues `sid`.
/// The OP makes a front-channel logout request from a page of its own, so the browser does not include the authenticator cookie, which is `SameSite=Lax`,
/// and without `sid` nothing in the request identifies the sessions to end.
/// The application then finds out that the user signed out at the OP when it next refreshes the SSO session, and only if the OP refuses to refresh it.
///
/// ### When the platform calls the controller
///
/// * [#refresh(String)] – whenever an application session with a session identifier is regenerated,
///   which happens for a request whose authenticator is not in the session cache ([IUserSession#currentSession]).
///   An application session that has expired is regenerated only if this refresh is successful.
///   The exception is a session that was replaced with a new one, if the new one has been used since: this method is not called,
///   and once such a session has expired, its authenticator is treated as stolen (see [IUserSession#currentSession(User, String, boolean, boolean)]).
/// * [#invalidate(String)] – when application sessions are removed by their session identifier ([IUserSession#clearAllWithSid(String)]):
///   upon logout, upon a front-channel logout request, and when a refresh is unsuccessful.
/// * [#tokens(String)] – upon logout of an application session with a session identifier, before the session is removed.
///
/// The other operations of [IUserSession] that remove application sessions do not call the controller:
/// [IUserSession#clearSession], [IUserSession#clearAll], [IUserSession#clearUntrusted] and [IUserSession#clearExpired].
/// Neither does the removal of all sessions of a user upon a suspected authenticator theft.
/// Any of them may leave an SSO session without an application session that refers to it.
/// Such an SSO session cannot be used through the application, as its tokens are used only for a request that is made with an application session that refers to it.
/// Its tokens remain stored, however, and removing the SSO sessions that no longer have application sessions is the responsibility of an implementation.
/// An SSO session is established before its first application session, so an implementation can distinguish a session that is being established from an abandoned one
/// by the time it was established or last refreshed.
///
@ImplementedBy(DefaultDoNothingSsoSessionControllerImpl.class)
public interface ISsoSessionController {

    /// Confirms with the OP that the SSO session identified by `sid` is still honoured, e.g., by refreshing its tokens with the refresh token.
    /// An implementation should take into account restarts of application servers and concurrent requests,
    /// where an established SSO session is yet to be restored from its persistent state.
    ///
    /// The result determines what happens to the application sessions with `sid`:
    /// * a successful result keeps them: the application session is regenerated, and the SSO session is refreshed again when that session is next regenerated;
    /// * an unsuccessful result ends them: the platform removes all application sessions with `sid`, and calls [#invalidate(String)];
    ///   the request is denied, even if the removal fails.
    ///
    /// Hence, an unsuccessful result is for a refusal by the OP (the session was revoked, the user was disabled), and for an SSO session that does not exist.
    ///
    /// A failure to obtain an answer (the OP is unreachable, a timeout) is for an implementation to judge.
    /// Reported as an unsuccessful result, it ends the sessions of every user whose application session is regenerated during an outage of the OP, although their SSO sessions are still valid.
    /// Reported as a successful result, it keeps a session without a confirmation by the OP.
    /// So an implementation reports success only for as long as it is prepared to go without a confirmation (e.g., for a limited time since the last one),
    /// and an unsuccessful result after that.
    ///
    /// Outcomes are reported by the result, not by exceptions.
    /// An exception thrown by this method, or a `null` result, is logged as an error, and ends no session:
    /// the request proceeds with the previous application session, unless that has expired, in which case the request is denied.
    ///
    /// The order of the refresh and the regeneration depends on whether the application session has expired:
    /// * one that has not expired is regenerated first, so by the time of the refresh the regenerated session has been saved, and the previous one has been prolonged if it was about to expire;
    /// * one that has expired is not valid unless the OP confirms the SSO session, so it is refreshed first, and regenerated only if the result is successful;
    ///   requests made at the same time with the same authenticator each wait for their own refresh, and a request that finds the session regenerated by another one in the meantime proceeds with it;
    ///   a session that was removed during the refresh (e.g., by a logout) is not regenerated, and the request is denied;
    ///   after an exception or a `null` result, nothing is changed, and the requests that follow are denied as well, until a refresh is successful.
    ///
    /// @param sid  the session identifier of the application session that is being regenerated, as supplied when that session was created; never `null`
    /// @return  a result that is successful to keep the application sessions with `sid`, and unsuccessful to end them; never `null`
    ///
    Result refresh(String sid);

    /// Removes the SSO session identified by `sid`, from memory and from persistent storage.
    ///
    /// The platform calls this method before it deletes the application sessions with `sid`, within the same database transaction.
    /// An exception thrown by this method is logged, and does not prevent the application sessions from being deleted.
    /// If the method fails after it has joined that transaction (e.g., it is annotated with `@SessionRequired`), the transaction is rolled back,
    /// together with the changes that the method made, and the application sessions are deleted in a new transaction.
    ///
    /// The value of `sid` may come from a front-channel logout request, which is not authenticated.
    /// So it may be any value, including one that identifies no SSO session, and the method may be called more than once for the same value.
    ///
    /// @param sid  a session identifier; never empty
    ///
    void invalidate(String sid);

    /// Returns the tokens of the SSO session identified by `sid`, or an empty result if there is no such session.
    ///
    /// The platform uses the ID token only.
    /// Where an application is configured with a sign-out URI of the OP, the platform redirects the browser to it upon logout,
    /// with the ID token as `id_token_hint`, by which the OP identifies the session to end (`LogoutResource`).
    /// With an empty result, the redirect is made without the hint.
    ///
    /// @param sid  the session identifier of the application session that is being logged out
    /// @return  the tokens, if any
    ///
    default Optional<Tokens> tokens(String sid) {
        return Optional.empty();
    }

    /// The tokens of an SSO session.
    ///
    /// The platform uses [#idToken()] only (see [ISsoSessionController#tokens(String)]).
    /// The refresh and access tokens are there for an implementation's own use.
    /// All three are required, so an implementation that has no value for the refresh or the access token supplies a placeholder.
    ///
    record Tokens(String idToken, String refreshToken, String accessToken) {
        public Tokens {
            Objects.requireNonNull(idToken, "idToken cannot be null");
            Objects.requireNonNull(refreshToken, "refreshToken cannot be null");
            Objects.requireNonNull(accessToken, "accessToken cannot be null");
        }
    }

}
