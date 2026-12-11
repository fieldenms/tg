package ua.com.fielden.platform.test.ioc;

import jakarta.inject.Singleton;
import javax.transaction.Synchronization;
import org.hibernate.Session;
import ua.com.fielden.platform.dao.ISessionEnabled;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.session.ISsoSessionController;
import ua.com.fielden.platform.security.user.User;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/// An SSO session controller for testing, whose invalidation of SSO sessions can be made to fail within its session scope, while enabled by [#failInvalidationWith(Throwable)],
/// or to make the transaction within which it runs fail after it has been committed, while enabled by [#failAfterCommitWith(RuntimeException)].
///
/// Invalidation runs within a session scope, nested in the scope of the caller if it has one,
/// as it would in an implementation that deletes SSO sessions through a companion.
/// Otherwise, the controller does nothing, as the default implementation, unless [#refuseRefresh(boolean)] makes it refuse to refresh SSO sessions,
/// or [#failRefreshWith(RuntimeException)] or [#omitRefreshResult(boolean)] make its refresh break the contract.
/// [#beforeNextRefresh(Runnable)] runs an action during the next refresh, to make another request complete while that refresh is waiting.
///
/// The controller records the session identifiers that it is called with ([#refreshedSids()], [#invalidatedSids()]), until [#reset()].
///
/// The controller is a singleton, so that a test configures the same instance that companions use.
/// Without a scope, Guice would create a new instance for each injection point: the instance a test obtains from the injector would differ from the one injected into `UserSessionDao`,
/// and making it fail would have no effect on the companion.
/// As a consequence, the session and the transaction GUID that `SessionInterceptor` assigns to the controller, as to any [ISessionEnabled], are shared by all its users.
/// This is harmless, as the controller reads its session only within `invalidate`, and only if [#failAfterCommitWith(RuntimeException)] has set a failure, after the interceptor has assigned the session for that invocation.
/// Tests that set such a failure call `invalidate` from a single thread, so concurrent calls of `invalidate` never read the session.
///
@Singleton
public class SsoSessionControllerForTesting implements ISsoSessionController, ISessionEnabled {

    private volatile Throwable invalidationFailure;
    private volatile RuntimeException afterCommitFailure;
    private volatile boolean refreshRefused;
    private volatile RuntimeException refreshFailure;
    private volatile boolean refreshResultOmitted;
    private final AtomicReference<Runnable> beforeNextRefresh = new AtomicReference<>();
    private final List<String> refreshedSids = new CopyOnWriteArrayList<>();
    private final List<String> invalidatedSids = new CopyOnWriteArrayList<>();
    private Session session;
    private String transactionGuid;

    /// Makes invalidation fail with `failure`, an unchecked exception or an error, thrown within its session scope, or, if `failure` is `null`, makes it succeed.
    ///
    public void failInvalidationWith(final Throwable failure) {
        if (failure != null && !(failure instanceof RuntimeException) && !(failure instanceof Error)) {
            throw new IllegalArgumentException("The failure must be an unchecked exception or an error.");
        }
        this.invalidationFailure = failure;
    }

    /// Makes the transaction within which SSO sessions are invalidated fail after it has been committed, with `failure` thrown by a synchronization that Hibernate notifies after the commit,
    /// or, if `failure` is `null`, makes invalidation succeed.
    ///
    public void failAfterCommitWith(final RuntimeException failure) {
        this.afterCommitFailure = failure;
    }

    /// Makes [#refresh(String)] return an unsuccessful result, as an OP that refuses to refresh a session, if `refused` is `true`, and a successful one otherwise.
    ///
    public void refuseRefresh(final boolean refused) {
        this.refreshRefused = refused;
    }

    /// Makes [#refresh(String)] throw `failure`, instead of reporting the outcome by its result, or, if `failure` is `null`, makes it return a result.
    ///
    public void failRefreshWith(final RuntimeException failure) {
        this.refreshFailure = failure;
    }

    /// Makes [#refresh(String)] return `null` instead of a result, if `omitted` is `true`.
    ///
    public void omitRefreshResult(final boolean omitted) {
        this.refreshResultOmitted = omitted;
    }

    /// Makes the next call of [#refresh(String)] run `action` before it returns, as if another request completed while that refresh was waiting (e.g., for the OP).
    /// The action runs once, so a refresh that the action itself makes proceeds as usual.
    ///
    public void beforeNextRefresh(final Runnable action) {
        beforeNextRefresh.set(action);
    }

    /// The session identifiers that [#refresh(String)] was called with since the last [#reset()], in the order of the calls.
    /// As `null` cannot be an element of the returned list, a call with `null` is represented by an empty string.
    ///
    public List<String> refreshedSids() {
        return List.copyOf(refreshedSids);
    }

    /// The session identifiers that [#invalidate(String)] was called with since the last [#reset()], in the order of the calls.
    /// As `null` cannot be an element of the returned list, a call with `null` is represented by an empty string.
    ///
    public List<String> invalidatedSids() {
        return List.copyOf(invalidatedSids);
    }

    /// Restores the controller to its initial state: it refreshes and invalidates successfully, and has no calls recorded.
    ///
    public void reset() {
        invalidationFailure = null;
        afterCommitFailure = null;
        refreshRefused = false;
        refreshFailure = null;
        refreshResultOmitted = false;
        beforeNextRefresh.set(null);
        refreshedSids.clear();
        invalidatedSids.clear();
    }

    @Override
    public Result refresh(final String sid) {
        refreshedSids.add(sid == null ? "" : sid);
        final Runnable action = beforeNextRefresh.getAndSet(null);
        if (action != null) {
            action.run();
        }
        final RuntimeException failure = refreshFailure;
        if (failure != null) {
            throw failure;
        }
        if (refreshResultOmitted) {
            return null;
        }
        return refreshRefused ? Result.failure("The OP refused to refresh the session.") : Result.successful(sid);
    }

    @Override
    @SessionRequired
    public void invalidate(final String sid) {
        invalidatedSids.add(sid == null ? "" : sid);
        switch (invalidationFailure) {
            case RuntimeException ex -> throw ex;
            case Error err -> throw err;
            case null, default -> {}
        }
        final RuntimeException failure = afterCommitFailure;
        if (failure != null) {
            getSession().getTransaction().registerSynchronization(new Synchronization() {
                @Override
                public void beforeCompletion() {
                }

                @Override
                public void afterCompletion(final int status) {
                    throw failure;
                }
            });
        }
    }

    @Override
    public Session getSession() {
        return session;
    }

    @Override
    public void setSession(final Session session) {
        this.session = session;
    }

    @Override
    public String getTransactionGuid() {
        return transactionGuid;
    }

    @Override
    public void setTransactionGuid(final String guid) {
        this.transactionGuid = guid;
    }

    @Override
    public User getUser() {
        return null;
    }

}
