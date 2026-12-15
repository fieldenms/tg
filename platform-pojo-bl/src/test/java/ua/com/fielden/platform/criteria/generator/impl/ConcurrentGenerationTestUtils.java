package ua.com.fielden.platform.criteria.generator.impl;

import java.util.ArrayList;
import java.util.Optional;
import java.util.concurrent.Phaser;
import java.util.function.BiFunction;

/**
 * Utilities for concurrent type generation tests.
 */
public class ConcurrentGenerationTestUtils {

    /**
     * Creates and starts multiple threads that generate exactly the same type with the same name in its {@link AbstractWorkerForTypeGenerationTests#doGenTypeWork()} method.
     * Fails with the error of the first worker that fails, if any.
     * 
     * @param <W>
     * @param workerCreator
     * @throws InterruptedException
     */
    public static <W extends AbstractWorkerForTypeGenerationTests> void performConcurrentTypeGenerationTest(final BiFunction<Integer, Phaser, W> workerCreator) throws InterruptedException {
        final Phaser phaser = new Phaser(); // phaser is employed here to start worker threads as simultaneous as possible
        phaser.register(); // register the phaser with the current thread

        // create and start worker threads (waiting for the phaser) that would perform identical type generation logic
        final var workers = new ArrayList<W>();
        for (int index = 1; index < 10; index ++) {
            final W worker = workerCreator.apply(index, phaser);
            worker.start();
            workers.add(worker);
        }

        // release the phaser to allow worker threads to do their thing
        phaser.arriveAndAwaitAdvance();
        for (final var worker : workers) {
            worker.join();
        }

        for (final var worker : workers) {
            worker.error().ifPresent(error -> { throw new AssertionError("Worker [%s] failed.".formatted(worker.getName()), error); });
        }
    }

    /**
     * A helper thread class that performs type generation.
     */
    public static abstract class AbstractWorkerForTypeGenerationTests extends Thread {
        private final Phaser phaser;
        private Throwable error;

        public AbstractWorkerForTypeGenerationTests(final String name, final Phaser phaser) {
            this.phaser = phaser;
            phaser.register();
            setName(name);
        }

        @Override
        public void run() {
            try {
                phaser.arriveAndAwaitAdvance();
                // do actual work here...
                doGenTypeWork();
            } catch (final Throwable ex) {
                error = ex;
            }
        }

        /// Returns the error with which this worker failed, if it did.
        ///
        public Optional<Throwable> error() {
            return Optional.ofNullable(error);
        }

        /**
         * Performs actual type generation.
         */
        public abstract void doGenTypeWork() throws Exception;

    }

}