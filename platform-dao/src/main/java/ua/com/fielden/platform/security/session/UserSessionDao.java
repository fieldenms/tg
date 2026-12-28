package ua.com.fielden.platform.security.session;

import com.google.common.cache.Cache;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import com.google.inject.Inject;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.joda.time.DateTime;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import ua.com.fielden.platform.cypher.LogReference;
import ua.com.fielden.platform.cypher.SessionIdentifierGenerator;
import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.ConditionModel;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.meta.IDomainMetadata;
import ua.com.fielden.platform.security.annotations.SessionCache;
import ua.com.fielden.platform.security.annotations.SessionHashingKey;
import ua.com.fielden.platform.security.annotations.TrustedDeviceSessionDuration;
import ua.com.fielden.platform.security.annotations.UntrustedDeviceSessionDuration;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.types.either.Either;
import ua.com.fielden.platform.utils.IUniversalConstants;

import java.security.SignatureException;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.Date;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.stream.Stream;

import static com.google.common.util.concurrent.Uninterruptibles.sleepUninterruptibly;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.AbstractEntity.VERSION;
import static ua.com.fielden.platform.entity.factory.EntityFactory.newPlainEntity;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.*;
import static ua.com.fielden.platform.security.session.Authenticator.*;

/// DAO implementation for companion object {@link IUserSession}.
///
/// Authenticators, series IDs and SSO session identifiers are never written to logs, as each is sufficient to use or to end a session.
/// Log messages refer to them with [Authenticator#logRef()] and [LogReference], which identify a value consistently without disclosing it.
///
/// Session times — the expiry time and the time of last access — are instants of the server clock, [IUniversalConstants#serverNow].
/// [IUniversalConstants#now] is not used, as in the independent time-zone mode it shifts the instant by the offset of the request time-zone,
/// whereas sessions are established, validated and cleared during requests from different time-zones, and outside of requests.
///
/// ### Replaced sessions
///
/// A session is replaced with a new one from time to time ([#currentSession(User, String, boolean, boolean)]), but the browser receives the new authenticator only with the response.
/// That may take long, or not happen at all: a request may run for many minutes, and a connection may be lost.
/// Until then, the browser makes its requests with the authenticator of the replaced session, e.g., from other tabs.
///
/// Therefore, a replaced session remains valid until its successor is used, which tells that the browser has received the new authenticator.
/// Only then is the replaced session *retired* ([#retireSession(Long, Long)]): it remains valid for a few more minutes, for requests that were made earlier, but is not replaced again.
/// An authenticator carries the ID of the session that was replaced ([Authenticator#replacedSessionId()]), which identifies the session to retire.
///
/// Requests that are answered from the cache count as well, but only once the successor is [#MIN_AGE_OF_USED_SESSION_SECS] old.
/// Browsers save cookies to disk with a delay, so one that crashes soon after it has received a new authenticator may return with the replaced one.
///
/// ### Generations
///
/// Requests that are made with the same authenticator may each receive a successor.
/// These successors form a *generation*.
/// The browser keeps only one authenticator at a time, but may use several successors one after another, as each response with a new one replaces the one that the browser has.
/// Whichever is used first represents its generation ([#representativeOf(UserSession, Authenticator)]): the successor of any session of a generation carries the ID of the representative.
/// Therefore, the first use of any session of the next generation retires the whole generation.
///
/// ### Stolen authenticators
///
/// A browser that has used an authenticator of a later generation does not return to an earlier one.
/// Therefore, an authenticator that is presented after its generation was retired, and the few minutes have passed, tells that two parties have had it or the one that it replaced, and so one of these was most likely stolen.
/// It may be presented by either of them: the adversary, if the user has continued to work, or the user, if the adversary has moved on first.
/// Hence, all sessions of the user are removed, and only the user can log in again.
///
/// Two parties that work at the same time, each with a successor of the same authenticator, are recognised as soon as one of them gets ahead of the other by a generation, and the few minutes have passed.
///
/// This requires the records of retired sessions, which is why such records outlive the expiry of their sessions, and of the successors of these ([#clearExpired(User)]).
///
@EntityType(UserSession.class)
public class UserSessionDao extends CommonEntityDao<UserSession> implements IUserSession {

    private static final DateTimeFormatter formatter = DateTimeFormat.forPattern("yyyy-MM-dd HH:mm:ss.SSS");

    /// The age, in seconds, from which a session that is found in the cache counts as used, and retires the one that it has replaced.
    /// It should exceed the time that browsers take to save a cookie to disk, which is up to 30 seconds for those based on Chromium.
    /// The longer it is, the longer two parties with the same authenticator can both receive its successor from the cache, which delays the recognition of theft.
    ///
    private static final int MIN_AGE_OF_USED_SESSION_SECS = 60;

    /// The number of attempts to remove sessions once theft is suspected (see [#removeUponSuspectedTheft(User, IntSupplier)]).
    private static final int REMOVAL_ATTEMPTS = 5;
    /// The delay before the second attempt, in milliseconds.
    /// Each further delay is longer by as much.
    private static final int REMOVAL_DELAY_MILLIS = 50;

    private final Logger logger = getLogger(UserSessionDao.class);
    /// A key to be used for hashing authenticators and series ID before storing them.
    private final String hashingKey;
    private final int trustedDurationMins;
    private final int untrustedDurationMins;
    private final SessionIdentifierGenerator crypto;
    private final Cache<String, UserSession> cache;
    private final IUniversalConstants constants;
    private final ISsoSessionController ssoSessionController;
    private final IDomainMetadata domainMetadata;

    @Inject
    public UserSessionDao(
            final @SessionHashingKey String hashingKey,
            final @TrustedDeviceSessionDuration int trustedDurationMins,
            final @UntrustedDeviceSessionDuration int untrustedDurationMins,
            final @SessionCache Cache<String, UserSession> cache,
            final IUniversalConstants constants,
            final SessionIdentifierGenerator crypto,
            final ISsoSessionController ssoSessionController,
            final IDomainMetadata domainMetadata)
    {
        this.constants = constants;
        this.hashingKey = hashingKey;
        this.trustedDurationMins = trustedDurationMins;
        this.untrustedDurationMins = untrustedDurationMins;
        this.crypto = crypto;
        this.cache = cache;
        this.ssoSessionController = ssoSessionController;
        this.domainMetadata = domainMetadata;
    }

    @Override
    @SessionRequired
    public Either<Long, UserSession> save(final UserSession entity, final Optional<fetch<UserSession>> maybeFetch) {
        return super.save(entity, maybeFetch);
    }

    @Override
    @SessionRequired
    public void clearSession(final UserSession session) {
        // The session that was replaced may still be valid, as its authenticator is accepted until the new one is used.
        final Set<Long> replacedSessionIds = session.getAuthenticator().map(Authenticator::replacedSessionIds).orElseGet(Set::of);
        invalidateCache(Sets.union(replacedSessionIds, Set.of(session.getId())));
        defaultDelete(session);
        if (!replacedSessionIds.isEmpty()) {
            defaultBatchDelete(replacedSessionIds);
        }
    }
    
    @Override
    @SessionRequired
    public int clearAll(final User user) {
        final var query = select(UserSession.class).where().prop(UserSession.USER).eq().val(user).model();

        final int count = count(query);
        if (count > 0) {
            logger.info(() -> "Removing [%s] sessions for user [%s].".formatted(count, user.getKey()));
            invalidateCache(query);
            defaultBatchDelete(query);
        }
        return count;
    }

    @Override
    @SessionRequired
    public void clearUntrusted(final User user) {
        final var query = select(UserSession.class)
                .where()
                .prop(UserSession.USER).eq().val(user).and().prop(UserSession.TRUSTED).eq().val(false)
                .model();
        invalidateCache(query);
        defaultBatchDelete(query);
    }

    @Override
    @SessionRequired
    public void clearAll() {
        defaultBatchDelete(select(UserSession.class).model());
        cache.invalidateAll();
    }

    @Override
    @SessionRequired
    public void clearUntrusted() {
        final var query = select(UserSession.class).where().prop(UserSession.TRUSTED).eq().val(false).model();
        invalidateCache(query);
        defaultBatchDelete(query);
    }

    @Override
    @SessionRequired
    public void clearExpired(final User user) {
        try {
            final var query = select(UserSession.class)
                    .where()
                    .prop(UserSession.USER).eq().val(user)
                    .and().condition(expiredAndOfNoUse())
                    .model();
            invalidateCache(query);
            defaultBatchDelete(query);
        } catch (final Exception ex) {
            logger.error(() -> "Could not clear expired sessions for user [%s].".formatted(user), ex);
        }
    }

    @Override
    @SessionRequired
    public void clearExpired() {
        final var query = select(UserSession.class).where().condition(expiredAndOfNoUse()).model();
        invalidateCache(query);
        defaultBatchDelete(query);
    }

    /// A condition for sessions that have expired, except those that are still needed to recognise a stolen authenticator.
    ///
    /// The record of a retired session is needed for as long as its authenticator, or that of any of its successors, may be presented.
    /// A session has no more successors once it has been retired or has expired, so all of them expire within the duration of a session since then.
    /// This matters only for trusted devices, as the original duration of a session of an untrusted device is over by the time that it expires after being retired.
    ///
    private ConditionModel expiredAndOfNoUse() {
        final DateTime now = constants.serverNow();
        final ConditionModel ofNoUse = cond()
                .prop(VERSION).eq().val(0)
                .or().prop(UserSession.TRUSTED).eq().val(false)
                .or().prop(UserSession.EXPIRY_TIME).lt().val(now.minusMinutes(trustedDurationMins).toDate())
                .model();
        return cond().prop(UserSession.EXPIRY_TIME).lt().val(now.toDate()).and().condition(ofNoUse).model();
    }

    @Override
    public int clearAllWithSid(final String sid) {
        // If `sid` is empty, no session can be identified for clearing/invalidation.
        if (StringUtils.isEmpty(sid)) {
            return 0;
        }

        try {
            // Delete user sessions and SSO sessions from the database in a separate transaction.
            final int count = deleteSessionsBySid(sid);
            logger.info(() -> "User sessions deleted [%s] for sid [%s].".formatted(count, LogReference.of(sid)));
            return count;
        } finally {
            // Remove all matching user sessions from cache, even if the DB delete failed.
            // The DB failure may follow a deletion that has been committed, (e.g., if a synchronization that Hibernate notifies after the commit fails),
            // in which case the cached sessions are no longer valid and must be removed.
            cache.invalidateAll(Maps.filterValues(cache.asMap(), us -> sid.equals(us.getSid())).keySet());
        }
    }

    /// This method is used strictly to enforce deletion in a separate transaction.
    ///
    /// @param sid  SSO session identifier.
    /// @return  the number of deleted sessions.
    ///
    @SessionRequired(allowNestedScope = false)
    protected int deleteSessionsBySid(final String sid) {
        // First, try invalidating SSO sessions, but do not fail in case exceptions as this is a less critical part.
        try {
            ssoSessionController.invalidate(sid);
        } catch (final Exception ex) {
            logger.error(() -> "Could not invalidate SSO sessions for sid [%s].".formatted(LogReference.of(sid)), ex);
        }

        // Second, but more importantly, invalidate user sessions.
        try {
            return this.defaultBatchDelete(select(UserSession.class).where().prop(UserSession.SID).eq().val(sid).model());
        } catch (final Exception ex) {
            logger.error(() -> "Could not delete user sessions by sid [%s].".formatted(LogReference.of(sid)), ex);
            return 0;
        }
    }

    /// A helper method to remove sessions from cache.
    ///
    /// @param q  a query for retrieving user session to be removed from cache.
    ///
    private void invalidateCache(final EntityResultQueryModel<UserSession> q) {
        // Without cached sessions, there is nothing to remove, and the query is not needed.
        if (cache.size() == 0) {
            return;
        }
        // Lightweight instances keep the memory footprint small, as the query may match many sessions (e.g., when clearing expired sessions of all users).
        final var qem = from(q).with(fetchIdOnly(UserSession.class)).lightweight().model();
        final Set<Long> ids = new HashSet<>();
        try (final var stream = stream(qem, 100)) {
            stream.map(UserSession::getId).forEach(ids::add);
        }
        invalidateCache(ids);
    }

    /// Removes the sessions with `sessionIds` from cache under every authenticator they are cached for.
    /// A session that replaces another one is cached for the authenticators of both (see [#newSessionToReplaceOld(User, boolean, Optional, Optional, String)]).
    ///
    private void invalidateCache(final Set<Long> sessionIds) {
        if (!sessionIds.isEmpty()) {
            cache.invalidateAll(Maps.filterValues(cache.asMap(), session -> sessionIds.contains(session.getId())).keySet());
        }
    }

    /// Removes all sessions that are associated with users that have been associated with the provided series ID. There should at most be only one such user (but potentially
    /// multiple sessions) due to cryptographic randomness of series IDs.
    ///
    /// @param seriesId  a session identifier.
    /// @return  the number of removed sessions.
    ///
    @SessionRequired
    protected int removeSessionsForUsersBy(final String seriesId) {
        final var query = select(UserSession.class).where().prop(UserSession.SERIES_ID).eq().val(seriesHash(seriesId)).model();

        // Count the number of sessions to be removed...
        final int count = count(query);
        if (count > 0) {
            // Get all those sessions and using their users, clear all sessions (there could more than the ones retrieved) associated with those users
            logger.warn(() -> "Removing specific session (%s) for all affected users due to a suspected stolen session authenticator.".formatted(count));
            final var qem = from(query).with(fetchAll(UserSession.class)).model();
            stream(qem).forEach(ss -> clearAll(ss.getUser()));
        }

        return count;
    }

    /// A convenient method for hashing the passed in series id.
    ///
    /// @param seriesId  a session identifier.
    /// @return  a cryptographically secure hash for `sessionId`.
    ///
    private String seriesHash(final String seriesId) {
        final String seriesIdHash;
        try {
            seriesIdHash = crypto.calculateRFC2104HMAC(seriesId, hashingKey);
        } catch (final SignatureException ex) {
            final String msg = "Could not hash a series ID.";
            logger.error(msg, ex);
            throw new SecurityException(msg, ex);
        }
        return seriesIdHash;
    }

    /// The main goal of this method is to validate and refresh the user session, which happens for each request.
    /// The validation part has a very strong role for detecting fraudulent attempts to access the system,
    /// or indications of compromised users with their authenticators stolen.
    ///
    /// If the presented authenticator is present in the cache, then it is considered to be valid.
    ///
    /// Please note that the fact that the first argument is a [User] instance.
    /// This means that the username has already been verified and identified as belonging to an active user account.
    ///
    @Override
    //@SessionRequired -- db session should not be used here
    public Optional<UserSession> currentSession(final User user, final String authenticator, final boolean shouldConsiderTheftScenario, final boolean skipRegeneration) {
        // Reconstruct authenticator from string and then proceed with its validation.
        // In case of validation failure, no reason should be provided to the outside as this could reveal too much information to a potential adversary.
        final Authenticator auth = fromString(authenticator);

        // Check the cache first -- all authenicators in cache are considered valid.
        // But just in case, make sure that the current user matches the authenticator's username.
        final UserSession cachedSession = cache.getIfPresent(authenticator);
        if (cachedSession != null && user.getKey().equals(auth.username)) {
            // As for sessions that are not in the cache, requests that skip regeneration change nothing.
            if (!skipRegeneration) {
                countUseOfCachedSession(cachedSession, auth, user);
            }
            return Optional.of(cachedSession);
        }

        // The authenticator is not in cache, a full authentication and series id regeneration process is in order.
        // Verify authenticator's authenticity using its hash and the application hashing key.
        try {
            if (!crypto.verifyRFC2104HMAC(auth.token, hashingKey, auth.hash)) {
                // Authenticator has been tampered with.
                logger.warn(() -> "The provided authenticator [%s] cannot be verified. A tampered authenticator is suspected.".formatted(auth.logRef()));
                // Remove user sessions that are identified with the provided series ID.
                // Series ID is the only possibly reliable piece of the authenticator at this stage as it is hard to forge algorithmically.
                // Therefore, in the worst case scenario that an authenticator has been stolen and the series ID is being reused,
                // all sessions for users that are associated with that series ID should be removed.
                // This is because those users (should really be just one due to serial ID cryptographic randomness) have most likely been compromised.
                // It is also possible that the provided series ID is fraudulent and does not match any existing sessions
                // Then, no problems -- just deny the access and request explicit re-authentication.
                final int count = removeUponSuspectedTheft(user, () -> removeSessionsForUsersBy(auth.seriesId));
                logger.debug(() -> "Removed %s session(s) for series ID [%s].".formatted(count, LogReference.of(auth.seriesId)));
                return Optional.empty();
            }

        } catch (final SignatureException ex) {
            final String msg = "Could not calculate a hash for session authenticator.";
            logger.error(msg, ex);
            throw new SecurityException(msg, ex);
        }

        // The provided authenticator has been verified based on its content and hash.
        // This, however, does not guarantee that it has not been stolen and is not being used for illegal access to the system.
        // The next logical thing to check is whether the user making the request and the user specified in the authenticator match.
        if (!user.getKey().equals(auth.username)) {
            // Authenticator has been stolen.
            logger.warn(() -> "The provided authenticator [%s] does not reference the current user [%s]. A stolen authenticator is suspected.".formatted(auth.logRef(), user.getKey()));
            // Similarly, as described previously, we need to remove all sessions for user(s) that are associated with the series ID in the presented authenticator.
            final int count = removeUponSuspectedTheft(user, () -> removeSessionsForUsersBy(auth.seriesId));
            logger.debug(() -> "Removed %s session(s) for series ID [%s].".formatted(count, LogReference.of(auth.seriesId)));
            return Optional.empty();
        }

        // So far so good and there is a hope that the current request is authentic.
        // However, there is still a chance that it originates from an adversary...
        // Let's find a persisted session, and there should be one for an authentic request, associated with the specified user and series ID.
        final UserSession session = assignAuthenticator(findByKeyAndFetch(fetchAll(UserSession.class), user, seriesHash(auth.seriesId)), auth.seriesId, auth.version);

        // If the persisted session does not exist for a seemingly valid authenticator, it is most likely due to authenticator theft, and here is why:
        // An authenticator could have been stolen, and already successfully used by an adversary to access the system from a different device than the one it was stolen from.
        // When a legitimate user is trying to access the system by presenting a stolen authenticator which had already been used by an adversary (this leads to series ID regeneration),
        // there will be no session associated with it.
        // This means all sessions for this particular user should be invalidated (removed) to stop an adversary from accessing the system.
        if (session == null) {
            // Before failing authentication need to check the cache again to prevent false negatives during concurrent
            // requests from the same user (e.g. loading the application in multiple tabs).
            try {
                Thread.sleep(200);
            } catch (final InterruptedException ex) {
                logger.debug(() -> "Sleep interrupted.");
            }
            final UserSession us = cache.getIfPresent(authenticator);
            if (us != null) {
                return Optional.of(us);
            }

            // Remove all user sessions in the theft scenario.
            if (shouldConsiderTheftScenario) {
                // If the session was not found in the cache, then proceed with the theft story...
                logger.warn(() -> "A seemingly correct authenticator [%s] did not have a corresponding session record.".formatted(auth.logRef()));
                // In this case, sessions are removed based on the username and series ID, which are required, taking into consideration that the series ID could have been already regenerated.
                final int count = removeUponSuspectedTheft(user, () -> clearAllForUserAndBySeriesId(user, auth));
                logger.debug(() -> "Removed %s session(s) for series ID [%s].".formatted(count, LogReference.of(auth.seriesId)));
                return Optional.empty();
            }
            // Otherwise, just return an empty result, indicating no user session could be found.
            else {
                logger.warn(() -> "A seemingly correct authenticator [%s] did not have a corresponding session record, access denied (skip regeneration == %s).".formatted(auth.logRef(), skipRegeneration));
                return Optional.empty();
            }
        }

        // Only after we have a high probability for a legitimate user request, the identified session needs to be checked for expiration.
        // The time from the retrieved session should be used.
        // In the case of RSO, expired sessions should be invalidated, and the request denied.
        // In the case of SSO (SID is present), expired sessions can still be re-validated by attempting to refresh the SSO session via the silent flow.
        // A session without SID is a password (RSO) session, for which the SSO session controller is not called (see `ISsoSessionController`).
        final boolean sessionExpired = isExpired(session);
        final boolean sessionRso = session.getSid() == null;
        // The generation of a session is retired with its representative, which is the session itself unless another successor of the same session was used first.
        final UserSession representative = representativeOf(session, auth);
        // A retired session has expired because a later authenticator was used, rather than because the session was not used for long.
        // The browser that has used the later one does not present this one, so one of the two was most likely used by an adversary, and it is not known which (see the class documentation).
        // Unlike a missing session record, this is a reliable sign of theft, so it is acted upon regardless of `shouldConsiderTheftScenario`.
        if (isRetired(representative) && isExpired(representative)) {
            logger.warn(() -> "Authenticator [%s] was presented after a later one had been used, and was valid until [%s]. A stolen authenticator is suspected, access denied. Removing all sessions of user [%s].".formatted(
                    auth.logRef(), formatter.print(representative.getExpiryTime().getTime()), user));
            removeUponSuspectedTheft(user, () -> clearAll(user));
            return empty();
        }
        if (sessionExpired && sessionRso) {
            logger.warn(() -> "Session for user [%s] has expired at [%s], access denied (skip regeneration == %s).".formatted(user, formatter.print(session.getExpiryTime().getTime()), skipRegeneration));
            // If the authenticator has expired, then use this opportunity to clear all expired sessions for the current user.
            clearExpired(user);
            return empty();
        }

        // If this point is reached, the identified session is considered valid (almost, as it may still be an expired SSO session).
        // Need to decide whether a new session should be generated.
        // If not, return the identified session, even if it has expired, for the caller to decide what to do with it.
        if (skipRegeneration) {
            return of(session);
        }
        // A retired session is valid for requests that were made before the browser used the later authenticator, and these do not need a new one.
        // Otherwise, whoever has stolen the authenticator could turn the few minutes that remain into a session of their own.
        if (isRetired(representative)) {
            return sessionExpired ? empty() : of(session);
        }

        // A session that has expired, which at this point can only be an SSO session, is not valid unless the OP confirms its SSO session.
        // Hence, the SSO session is refreshed before anything is changed, and the session is regenerated only if the refresh is successful.
        // Regenerating it first would make the presented authenticator acceptable to the requests that follow, whatever the outcome of the refresh:
        // the new session is cached for that authenticator, and the expiry time of the expired session is moved forward.
        if (sessionExpired) {
            if (refreshSsoSession(session, user) != SsoRefresh.CONFIRMED) {
                return empty();
            }
            // Requests made at the same time with the same authenticator all wait for the refresh, which may take a while (e.g., a round trip to the OP).
            // The session regenerated by a request that completed in the meantime is cached for the presented authenticator (see `newSessionToReplaceOld`),
            // and is used instead of regenerating the session once more.
            final UserSession regeneratedMeanwhile = cache.getIfPresent(authenticator);
            if (regeneratedMeanwhile != null) {
                return of(regeneratedMeanwhile);
            }
        }

        // The browser has received the presented authenticator, and so does not need the one that was replaced with it.
        retireReplacedSession(session, auth, user);
        // The representative is determined again, as a request made at the same time may have been the first to use another successor.
        final Long representativeId = representativeOf(session, auth).getId();

        // Otherwise, let's generate a new session.
        try {
            // There is a slim chance that there could be a clash of `seriesId` for the same user...
            // In this case, we may need to implement a re-try...
            // But let's first see if that is a problem by logging warning to this effect.
            final UserSession newSession = newSessionToReplaceOld(user, session.isTrusted(), of(session), of(representativeId), session.getSid());
            // The replaced session remains valid until the new one is used, but no less than for the untrusted duration,
            // so that requests with its authenticator that miss the cache (e.g., on another node or after eviction) are accepted, instead of being treated as authenticator theft.
            boolean oldSessionRemoved = false;
            try {
                final DateTime minExpiryTime = constants.serverNow().plusMinutes(untrustedDurationMins);
                oldSessionRemoved = !prolongSession(session.getId(), user, minExpiryTime);
                // The representative determines for how long the old session is valid once the new one is used.
                if (!representativeId.equals(session.getId())) {
                    prolongSession(representativeId, user, minExpiryTime);
                }
            } catch (final Exception ex) {
                logger.info(() -> "Old session for user [%s] was not prolonged due to [%s].".formatted(user, ex.getMessage()));
            }

            // The old session may have been removed since it was found (e.g., by a logout, or together with all sessions of the user),
            // most likely while the SSO session of an expired session was being refreshed, which may take a while.
            // The new session must not outlive that removal, so it is removed, and the request is denied.
            // A removal by user or by `sid` from this point on covers the new session, which has the same user and the same `sid` as the old one.
            if (oldSessionRemoved) {
                logger.warn(() -> "Session for user [%s] with sid [%s] was removed while it was being regenerated, access denied.".formatted(user, LogReference.of(session.getSid())));
                try {
                    clearSession(newSession);
                } catch (final Exception ex) {
                    logger.error(() -> "Removing the regenerated session for user [%s] with sid [%s] did not succeed. Access denied.".formatted(user, LogReference.of(session.getSid())), ex);
                }
                return empty();
            }

            // Refresh the SSO session for `sid`, which uses a silent flow, unless that has been done above.
            // The session has not expired, so it is regenerated first: requests that are made at the same time find the new session in the cache.
            // By this point the new session has been saved, and the old one has been prolonged if it was about to expire (see `ISsoSessionController.refresh`).
            if (!sessionRso && !sessionExpired) {
                return switch (refreshSsoSession(session, user)) {
                    case CONFIRMED -> of(newSession);
                    case REFUSED -> empty();
                    // The outcome is the same as for a failure to save the new session: the request proceeds with the old session, which has not expired.
                    case FAILED -> of(session);
                };
            }

            return of(newSession);
        } catch (final Exception ex) {
            logger.warn(() -> "Saving of a new session for user [%s] did not succeed. Using previously verified session, if not expired: [%s].".formatted(user, !sessionExpired), ex);
            return sessionExpired ? empty() : of(session);
        }
    }

    /// Removes sessions with `removal`, because the authenticator that was presented as that of `user` is suspected to be stolen, and returns the number of removed sessions.
    ///
    /// Requests that are processed at the same time change the same sessions, so the database may abort a removal, e.g., to resolve a deadlock.
    /// The theft might not be recognised again after that, as the browser does not keep an authenticator that was rejected, and the other party would keep its session.
    /// Therefore, a removal that fails is repeated, each time in a transaction of its own, which `removal` should begin.
    ///
    /// If all attempts fail, this is logged as an error, and the result is 0.
    /// The request should be rejected regardless of the result.
    ///
    private int removeUponSuspectedTheft(final User user, final IntSupplier removal) {
        for (int attempt = 1; ; attempt++) {
            try {
                return removal.getAsInt();
            } catch (final Exception ex) {
                final int failedAttempt = attempt;
                if (failedAttempt == REMOVAL_ATTEMPTS) {
                    logger.error(() -> "Could not remove sessions upon a suspected theft of an authenticator of user [%s] after [%s] attempts. The sessions may still be in use.".formatted(user, REMOVAL_ATTEMPTS), ex);
                    return 0;
                }
                logger.warn(() -> "Attempt [%s] to remove sessions upon a suspected theft of an authenticator of user [%s] did not succeed, and will be repeated.".formatted(failedAttempt, user), ex);
                sleepUninterruptibly(Duration.ofMillis((long) REMOVAL_DELAY_MILLIS * failedAttempt));
            }
        }
    }

    /// The outcomes of refreshing an SSO session ([#refreshSsoSession(UserSession, User)]).
    ///
    private enum SsoRefresh {
        /// The controller returned a successful result.
        CONFIRMED,
        /// The controller returned an unsuccessful result, and the application sessions with the session identifier have been removed.
        REFUSED,
        /// The controller broke its contract: it threw an exception, or returned no result.
        FAILED
    }

    /// Refreshes the SSO session of `session`, which is a session with a session identifier.
    /// An unsuccessful result returned by [ISsoSessionController#refresh] ends the application sessions with that identifier, and the SSO session.
    /// An exception thrown by that method, or a missing result, ends no session, and is logged as an error.
    /// The caller decides how the request proceeds after such a failure.
    ///
    private SsoRefresh refreshSsoSession(final UserSession session, final User user) {
        final var sidRef = LogReference.of(session.getSid());
        final Result ssoRefreshed;
        try {
            ssoRefreshed = ssoSessionController.refresh(session.getSid());
        } catch (final Exception ex) {
            logger.error(() -> "Refreshing SSO session [%s] for user [%s] failed with an exception. The request proceeds with the presented session, unless that has expired.".formatted(sidRef, user), ex);
            return SsoRefresh.FAILED;
        }
        if (ssoRefreshed == null) {
            logger.error(() -> "Refreshing SSO session [%s] for user [%s] returned no result. The request proceeds with the presented session, unless that has expired.".formatted(sidRef, user));
            return SsoRefresh.FAILED;
        }
        if (!ssoRefreshed.isSuccessful()) {
            logger.info(() -> "SSO session [%s] for user [%s] was not refreshed, access denied. Removing user sessions with this sid.".formatted(sidRef, user));
            // The request is denied even if the removal fails, as the OP has refused the session.
            // Cached sessions with `sid` are removed regardless (see `clearAllWithSid`).
            try {
                clearAllWithSid(session.getSid());
            } catch (final Exception ex) {
                logger.error(() -> "Removing user sessions for SSO session [%s] for user [%s] did not succeed. Access denied.".formatted(sidRef, user), ex);
            }
            return SsoRefresh.REFUSED;
        }
        return SsoRefresh.CONFIRMED;
    }

    /// Ensures that a session that is now replaced with a new one does not expire before `minExpiryTime`, unless it was retired.
    /// A later expiry time remains as it is.
    /// This is done without regard for any concurrent modification, ignoring versioning to avoid conflict detection.
    ///
    /// @return  `false` if there is no session with `oldSessionId`, which means that it has been removed;
    ///          `true` otherwise, including the case where the update failed, as that says nothing about the session
    ///
    @SessionRequired(allowNestedScope = false)
    protected boolean prolongSession(final Long oldSessionId, final User user, final DateTime minExpiryTime) {
        final String expiryTime = columnName(UserSession.EXPIRY_TIME);
        final var sql = "UPDATE %s SET %s = CASE WHEN %s = 0 AND %s < ? THEN ? ELSE %s END WHERE %s = ?".formatted(
                tableName(), expiryTime, columnName(VERSION), expiryTime, expiryTime, columnName(ID));
        return getSession().doReturningWork(conn -> {
            try (final PreparedStatement ps = conn.prepareStatement(sql)) {
                final var timestamp = new java.sql.Timestamp(minExpiryTime.getMillis());
                ps.setTimestamp(1, timestamp);
                ps.setTimestamp(2, timestamp);
                ps.setLong(3, oldSessionId);
                return ps.executeUpdate() > 0;
            } catch (final Exception ex) {
                logger.warn(() -> "Could not update expiry time for old session for user [%s].".formatted(user), ex);
                return true;
            }
        });
    }

    /// Retires the session that was replaced with `cachedSession`, if `auth`, which was presented, is the authenticator of `cachedSession`,
    /// and that session is old enough to count as used (see [#MIN_AGE_OF_USED_SESSION_SECS]).
    /// A session is also cached for the authenticator that it has replaced, and presenting that one does not tell that the browser has received the new one.
    ///
    /// The time of last access of a cached session is the time when its use was last counted, or when it was established.
    /// Hence, most requests that are answered from the cache do not access the database.
    ///
    private void countUseOfCachedSession(final UserSession cachedSession, final Authenticator auth, final User user) {
        final DateTime now = constants.serverNow();
        if (auth.replacedSessionId().isPresent()
            && cachedSession.getAuthenticator().filter(auth::equals).isPresent()
            && !cachedSession.getLastAccess().after(now.minusSeconds(MIN_AGE_OF_USED_SESSION_SECS).toDate()))
        {
            cachedSession.setLastAccess(now.toDate());
            retireReplacedSession(cachedSession, auth, user);
        }
    }

    /// Retires the session that was replaced with `session`, if any.
    /// A failure to do so is logged, and does not affect the request.
    ///
    private void retireReplacedSession(final UserSession session, final Authenticator auth, final User user) {
        auth.replacedSessionId().ifPresent(replacedSessionId -> {
            try {
                retireSession(replacedSessionId, session.getId());
            } catch (final Exception ex) {
                logger.warn(() -> "Replaced session for user [%s] was not retired.".formatted(user), ex);
            }
        });
    }

    /// Retires a session that was replaced, once the authenticator of its successor has been used.
    /// The session expires within the untrusted duration, and presenting its authenticator after that is recognised as theft (see the class documentation).
    ///
    /// The version of a retired session is the ID of the successor that was used first, which represents its generation (see [#representativeOf(UserSession, Authenticator)]).
    /// The version of any other session is 0, as sessions are saved only once, when they are established (see [#isRetired(UserSession)]).
    /// A session is retired only once: using the same or another successor later changes nothing.
    /// If several successors are used at the same time, the database lets only one of them retire the session.
    ///
    @SessionRequired(allowNestedScope = false)
    protected void retireSession(final Long sessionId, final Long successorId) {
        final String expiryTime = columnName(UserSession.EXPIRY_TIME), version = columnName(VERSION);
        final var sql = "UPDATE %s SET %s = ?, %s = CASE WHEN %s > ? THEN ? ELSE %s END WHERE %s = ? AND %s = 0".formatted(
                tableName(), version, expiryTime, expiryTime, expiryTime, columnName(ID), version);
        getSession().doWork(conn -> {
            try (final PreparedStatement ps = conn.prepareStatement(sql)) {
                final var timestamp = new java.sql.Timestamp(constants.serverNow().plusMinutes(untrustedDurationMins).getMillis());
                ps.setLong(1, successorId);
                ps.setTimestamp(2, timestamp);
                ps.setTimestamp(3, timestamp);
                ps.setLong(4, sessionId);
                ps.executeUpdate();
            }
        });
    }

    /// Determines whether `session` was retired (see [#retireSession(Long, Long)]).
    ///
    private static boolean isRetired(final UserSession session) {
        return session.getVersion() > 0;
    }

    private boolean isExpired(final UserSession session) {
        return session.getExpiryTime().before(constants.serverNow().toDate());
    }

    /// Returns the session that represents the generation of `session`, which was identified by the verified authenticator `auth`.
    /// This is the first of the sessions with the same predecessor to have been used.
    /// It is `session` itself if none of them was used yet, or the records that tell this no longer exist.
    ///
    private UserSession representativeOf(final UserSession session, final Authenticator auth) {
        final IUserSession co = co(UserSession.class);
        return auth.replacedSessionId()
                .flatMap(co::findByIdOptional)
                .map(UserSession::getVersion)
                .filter(successorId -> successorId > 0 && !successorId.equals(session.getId()))
                .flatMap(co::findByIdOptional)
                .orElse(session);
    }

    private String tableName() {
        return domainMetadata.forEntity(UserSession.class).asPersistent().orElseThrow().data().tableName();
    }

    private String columnName(final String property) {
        return domainMetadata.forEntity(UserSession.class).property(property).asPersistent().orElseThrow().data().column().name;
    }

    @Override
    @SessionRequired
    public boolean isCurrent(final String authenticator) {
        final Authenticator auth = fromString(authenticator);
        // The series ID is sufficient to identify a session, but only the unique index of the user and the series ID makes this fast, as there are numerous records of replaced sessions.
        final boolean valid = count(select(UserSession.class)
                .where()
                .prop(UserSession.USER + "." + KEY).eq().val(auth.username)
                .and().prop(UserSession.SERIES_ID).eq().val(seriesHash(auth.seriesId))
                .and().prop(VERSION).eq().val(0)
                .and().prop(UserSession.EXPIRY_TIME).gt().val(constants.serverNow().toDate())
                .model()) > 0;
        // The browser has received a later authenticator if the replaced session was retired, and has none if that session was removed (e.g., by a logout).
        return valid && auth.replacedSessionId()
                .map(id -> count(select(UserSession.class).where().prop(ID).eq().val(id).and().prop(VERSION).eq().val(0).model()) > 0)
                .orElse(true);
    }

    @SessionRequired(allowNestedScope = false)
    protected int clearAllForUserAndBySeriesId(final User user, final Authenticator auth) {
        return clearAll(user) + removeSessionsForUsersBy(auth.seriesId);
    }

    @Override
    public final Optional<UserSession> currentSession(final User user, final String authenticator, final boolean skipRegeneration) {
        return currentSession(user, authenticator, true, skipRegeneration);
    }

    @Override
    public String genSeriesId() {
        return crypto.nextSessionId();
    }

    @Override
    @SessionRequired
    public UserSession newSession(final User user, final boolean isDeviceTrusted, final String sid) {
        return newSessionToReplaceOld(user, isDeviceTrusted, empty(), empty(), sid);
    }

    /// Creates a new session, puts it into cache, and replaces `oldSession`, if it was provided.
    /// The old session must have its authenticator assigned.
    ///
    /// @param representativeId  the ID of the session that represents the generation of `oldSession`, which the new authenticator carries, along with the ID of `oldSession` itself
    ///
    @SessionRequired
    protected UserSession newSessionToReplaceOld(final User user, final boolean isDeviceTrusted, final Optional<UserSession> oldSession, final Optional<Long> representativeId, final String sid) {
        // Let's first construct the next series id.
        final long[] replacedSessionIds = Stream.concat(oldSession.map(UserSession::getId).stream(), representativeId.stream()).distinct().mapToLong(Long::longValue).toArray();
        final String seriesId = mkSeriesId(genSeriesId(), replacedSessionIds);
        final UserSession session = new_().setUser(user).setSeriesId(seriesHash(seriesId)).setSid(sid);
        
        session.setTrusted(isDeviceTrusted);
        final Date expiryTime = calcExpiryTime(isDeviceTrusted);
        session.setExpiryTime(expiryTime);
        session.setLastAccess(constants.serverNow().toDate());

        // Authenticator needs to be computed and assigned after the session has been persisted.
        // Assign authenticator in the way as not to disturb the entity meta-state.
        final UserSession persisted = save(session);
        final UserSession saved = assignAuthenticator(persisted, seriesId, persisted.getVersion());

        // Need to cache the established session as a plain object.
        final UserSession userSessionForCache = saved.copyTo(newPlainEntity(UserSession.class, saved.getId()));
        userSessionForCache.setAuthenticator(saved.getAuthenticator().get());
        oldSession.flatMap(UserSession::getAuthenticator).ifPresent(auth -> cache.put(auth.toString(), userSessionForCache));
        cache.put(saved.getAuthenticator().get().toString(), userSessionForCache);
        return saved;
    }

    /// A convenient method for generating and assigning an authenticator to `userSession`.
    ///
    /// @param version  the version that the authenticator carries: that of a new session, or the one in the presented authenticator,
    ///                 which differs from the version of `userSession` once that session has been retired (see [#retireSession(Long, Long)])
    ///
    private UserSession assignAuthenticator(final UserSession userSession, final String seriesId, final long version) {
        // Let's be a bit more defensive.
        if (userSession == null) {
            return null;
        }
        try {
            userSession.beginInitialising();
            userSession.setAuthenticator(mkAuthenticator(userSession.getUser(), seriesId /* un-hashed */, version, userSession.getExpiryTime()));
        } finally {
            userSession.endInitialising();
        }
        return userSession;
    }

    /// A convenient method for instantiating an authenticator.
    ///
    @Override
    public Authenticator mkAuthenticator(final User user, final String seriesId, final long version, final Date expiryTime) {
        try {
            final String token = mkToken(user.getKey(), seriesId, version);
            final String hash = crypto.calculateRFC2104HMAC(token, hashingKey);
            return new Authenticator(Optional.of(expiryTime), token, hash);
        } catch (final SignatureException ex) {
            final String msg = "Could not make an authenticator.";
            logger.error(msg, ex);
            throw new SecurityException(msg, ex);
        }
    }

    /// Calculates a session expiry time based on the notion of trusted and untrusted devices.
    ///
    private Date calcExpiryTime(final boolean isDeviceTrusted) {
        return constants.serverNow().plusMinutes(isDeviceTrusted ? trustedDurationMins : untrustedDurationMins).toDate();
    }

    public Cache<String, UserSession> getCache() {
        return cache;
    }

}
