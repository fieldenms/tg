package ua.com.fielden.platform.cypher;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.Timeout;
import ua.com.fielden.platform.security.exceptions.PasswordHasherBusyException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.cypher.PasswordHasher.*;

/// Tests for hashing and verification of passwords by [PasswordHasher].
///
/// The expected hashes were computed with OpenSSL, for example:
/// ```
/// openssl kdf -binary -keylen 32 -kdfopt pass:'correct horse battery staple' -kdfopt salt:2uhnc4bbhiu9ovmgk3o8u6ga5v \
///             -kdfopt memcost:65536 -kdfopt iter:3 -kdfopt lanes:4 ARGON2ID | base64
/// ```
///
public class PasswordHasherTest {

    private static final String
            PASSWORD = "correct horse battery staple",
            SALT = "2uhnc4bbhiu9ovmgk3o8u6ga5v",
            HASH = "$argon2id$v=19$m=65536,t=3,p=4$S1pwLyyWpne9nZWcPKclV5E0L6dry7MV6EBdJWA1o04",
            HASH_WITH_OTHER_PARAMETERS = "$argon2id$v=19$m=19456,t=2,p=1$3F2KavfvtWHhICTUTp1V+GYFg+8mXuGND2x0LK1opqE",
            NON_ASCII_PASSWORD = "пароль 密码 – naïve",
            NON_ASCII_PASSWORD_HASH = "$argon2id$v=19$m=65536,t=3,p=4$FLHS1JdZk32ag5zw/dVnRs5y2yxQuiI63wcQZx70fRs",
            PBKDF2_HASH = "5D85DE29515B891134ACB243AFE0C7231DCC5855243202605579970E8CCC84FC";

    /// Makes a test fail rather than hang if a computation is not given its turn.
    @Rule
    public final Timeout timeout = Timeout.seconds(20);

    private final HasherWithRecordedComputations hasher = new HasherWithRecordedComputations();

    @Test
    public void hash_is_computed_with_Argon2id_and_includes_its_parameters() {
        assertEquals(HASH, hasher.hash(PASSWORD, SALT));
        assertEquals(NON_ASCII_PASSWORD_HASH, hasher.hash(NON_ASCII_PASSWORD, SALT));
    }

    @Test
    public void password_is_verified_against_its_hash() {
        assertTrue(hasher.verify(PASSWORD, SALT, HASH));
        assertTrue(hasher.verify(NON_ASCII_PASSWORD, SALT, NON_ASCII_PASSWORD_HASH));
    }

    @Test
    public void password_is_verified_with_the_parameters_of_its_hash() {
        assertTrue(hasher.verify(PASSWORD, SALT, HASH_WITH_OTHER_PARAMETERS));
        assertFalse(hasher.verify(PASSWORD + "r", SALT, HASH_WITH_OTHER_PARAMETERS));
    }

    @Test
    public void other_password_or_other_salt_is_not_verified() {
        assertFalse(hasher.verify("Correct horse battery staple", SALT, HASH));
        assertFalse(hasher.verify("", SALT, HASH));
        assertFalse(hasher.verify(PASSWORD, "3uhnc4bbhiu9ovmgk3o8u6ga5v", HASH));
    }

    @Test
    public void hash_that_was_altered_or_not_computed_with_Argon2id_is_not_verified() {
        assertFalse(hasher.verify(PASSWORD, SALT, PBKDF2_HASH));
        assertFalse(hasher.verify(PASSWORD, SALT, ""));
        assertFalse(hasher.verify(PASSWORD, SALT, HASH.substring(0, HASH.length() - 1)));
        assertFalse(hasher.verify(PASSWORD, SALT, HASH + "A"));
        assertFalse(hasher.verify(PASSWORD, SALT, HASH.replace("argon2id", "argon2i")));
        assertFalse(hasher.verify(PASSWORD, SALT, HASH.replace("S1pw", "S1pW")));
    }

    @Test
    public void parameters_of_a_hash_above_the_limits_are_not_used() {
        final var parameters = new Parameters(MEMORY_IN_KIB, PASSES, LANES);

        hasher.verify(PASSWORD, SALT, HASH.replace("m=65536,t=3", "m=262144,t=1"));
        hasher.verify(PASSWORD, SALT, HASH.replace("m=65536,t=3", "m=1024,t=12"));
        assertEquals(List.of(new Parameters(262144, 1, LANES), new Parameters(1024, 12, LANES)), List.copyOf(hasher.computations));

        hasher.computations.clear();
        assertFalse(hasher.verify(PASSWORD, SALT, HASH.replace("m=65536", "m=262145")));
        assertFalse(hasher.verify(PASSWORD, SALT, HASH.replace("t=3", "t=13")));
        assertEquals(List.of(parameters, parameters), List.copyOf(hasher.computations));
    }

    /// Otherwise, response times would disclose which users have not set their password, or have not reset it since it was hashed with another algorithm.
    ///
    @Test
    public void password_that_has_nothing_to_be_verified_against_takes_the_same_computation_as_any_other() {
        final var parameters = new Parameters(MEMORY_IN_KIB, PASSES, LANES);

        assertFalse(hasher.verify(PASSWORD, null, null));
        assertEquals(List.of(parameters), List.copyOf(hasher.computations));

        assertFalse(hasher.verify(PASSWORD, SALT, null));
        assertEquals(List.of(parameters, parameters), List.copyOf(hasher.computations));

        assertFalse(hasher.verify(PASSWORD, SALT, PBKDF2_HASH));
        assertEquals(List.of(parameters, parameters, parameters), List.copyOf(hasher.computations));
    }

    @Test
    public void number_of_concurrent_and_waiting_computations_is_limited_and_others_are_refused_until_some_of_them_complete() throws Exception {
        final var hasher = new HasherWithControlledComputations();
        final int maxRequests = MAX_CONCURRENT + MAX_WAITING;
        final var completed = new CountDownLatch(maxRequests);
        final var threads = new ArrayList<Thread>();
        for (int i = 0; i < maxRequests; i++) {
            threads.add(Thread.ofPlatform().daemon().start(() -> {
                hasher.hash(PASSWORD, SALT);
                completed.countDown();
            }));
        }
        assertTrue(hasher.started.tryAcquire(MAX_CONCURRENT, 10, SECONDS));
        awaitWaiting(threads);
        assertFalse("No more than the maximum number of computations should be concurrent.", hasher.started.tryAcquire(200, MILLISECONDS));

        final var ex = assertThrows(PasswordHasherBusyException.class, () -> hasher.hash(PASSWORD, SALT));
        assertEquals(ERR_BUSY, ex.getMessage());
        assertThrows(PasswordHasherBusyException.class, () -> hasher.verify(PASSWORD, SALT, HASH));
        assertThrows(PasswordHasherBusyException.class, () -> hasher.verify(PASSWORD, null, null));

        // Completion of a computation lets the next one start.
        hasher.permitted.release();
        assertTrue(hasher.started.tryAcquire(10, SECONDS));
        assertFalse(hasher.started.tryAcquire(200, MILLISECONDS));

        // Once all of them complete, others are accepted.
        hasher.permitted.release(maxRequests);
        assertTrue(completed.await(10, SECONDS));
        for (final Thread thread : threads) {
            thread.join(10_000);
        }
        assertEquals(MAX_CONCURRENT, hasher.maxConcurrent.get());
        hasher.hash(PASSWORD, SALT);
    }

    @Test
    public void failed_computations_do_not_prevent_others() {
        for (int i = 0; i < MAX_CONCURRENT + MAX_WAITING + 1; i++) {
            assertThrows(NullPointerException.class, () -> hasher.hash(null, SALT));
        }
        assertEquals(HASH, hasher.hash(PASSWORD, SALT));
    }

    /// Waits until all `threads` are blocked, either by a computation or by waiting for their turn.
    ///
    private static void awaitWaiting(final List<Thread> threads) throws InterruptedException {
        final long deadline = System.nanoTime() + SECONDS.toNanos(10);
        while (!threads.stream().allMatch(thread -> thread.getState() == Thread.State.WAITING)) {
            assertTrue("All requests should be waiting.", System.nanoTime() < deadline);
            Thread.sleep(5);
        }
    }

    /// Records the parameters of computations.
    ///
    private static class HasherWithRecordedComputations extends PasswordHasher {
        final ConcurrentLinkedQueue<Parameters> computations = new ConcurrentLinkedQueue<>();

        @Override
        byte[] compute(final String password, final String salt, final Parameters parameters) {
            computations.add(parameters);
            return super.compute(password, salt, parameters);
        }
    }

    /// Computations of this hasher complete only when permitted.
    ///
    private static class HasherWithControlledComputations extends PasswordHasher {
        final Semaphore
                started = new Semaphore(0),
                permitted = new Semaphore(0);
        final AtomicInteger
                concurrent = new AtomicInteger(),
                maxConcurrent = new AtomicInteger();

        @Override
        byte[] compute(final String password, final String salt, final Parameters parameters) {
            maxConcurrent.accumulateAndGet(concurrent.incrementAndGet(), Math::max);
            started.release();
            permitted.acquireUninterruptibly();
            concurrent.decrementAndGet();
            return new byte[32];
        }
    }

}
