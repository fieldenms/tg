package ua.com.fielden.platform.reflection.asm.impl;

import com.google.inject.Injector;
import org.junit.Test;
import ua.com.fielden.platform.criteria.generator.impl.ConcurrentGenerationTestUtils.AbstractWorkerForTypeGenerationTests;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.factory.IsPropertyAnnotation;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.reflection.asm.api.NewProperty;
import ua.com.fielden.platform.test.CommonEntityTestIocModuleWithPropertyFactory;
import ua.com.fielden.platform.test.EntityTestIocModuleWithPropertyFactory;
import ua.com.fielden.platform.test_entities.Entity;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Phaser;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;

import static com.google.common.util.concurrent.Uninterruptibles.awaitUninterruptibly;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.criteria.generator.impl.ConcurrentGenerationTestUtils.performConcurrentTypeGenerationTest;
import static ua.com.fielden.platform.reflection.asm.api.NewProperty.create;
import static ua.com.fielden.platform.reflection.asm.impl.DynamicTypeNamingService.nextTypeName;
import static ua.com.fielden.platform.utils.CollectionUtil.listOf;

/**
 * A test case to ensure correct concurrent generation of entity type using {@link TypeMaker#endModification()}.
 *
 * @author TG Team
 *
 */
public class TypeMakerConcurrentGenerationTest {
    private static final EntityTestIocModuleWithPropertyFactory module = new CommonEntityTestIocModuleWithPropertyFactory();
    private static final Injector injector = new ApplicationInjectorFactory().add(module).getInjector();
    private static EntityFactory entityFactory = injector.getInstance(EntityFactory.class);

    private static final String COLLECTIONAL_PROP = "newTestProp";

    @Test
    public void concurrent_type_generation_resulting_in_the_same_type_is_supported() throws InterruptedException {
        performConcurrentTypeGenerationTest((index, phaser) -> new Worker("Worker with phaser %s".formatted(index), phaser));

        final var genTypeOpt = DynamicEntityClassLoader.getDefault().findDefinedClass(Entity.class.getName() + "WithPredefinedName");
        assertTrue(genTypeOpt.isPresent());
        assertCollectionalPropertyIsInitialisedAndSettable(genTypeOpt.get());
    }

    @Test
    public void modifiedClass_yields_a_type_ready_for_use_even_if_another_thread_has_yet_to_complete_generating_it() {
        assertGeneratedTypeIsReadyForUseWhileAnotherThreadCompletesItsGeneration(
                (classLoader, name) -> classLoader.modifiedClass(name, Entity.class, typeMaker -> typeMaker.addProperties(newCollectionalProperty())));
    }

    @Test
    public void endModification_yields_a_type_ready_for_use_even_if_another_thread_has_yet_to_complete_generating_it() {
        assertGeneratedTypeIsReadyForUseWhileAnotherThreadCompletesItsGeneration(
                (classLoader, name) -> classLoader.startModification(Entity.class).addProperties(newCollectionalProperty()).modifyTypeName(name).endModification());
    }

    /// Generates a type with `generate` on another thread, which is suspended after it defines the type, before the definition returns.
    /// While that thread is suspended, generates the same type with `generate` on this thread, and asserts that the resulting type is ready for use.
    ///
    /// @param generate  generates a type with [#COLLECTIONAL_PROP], named as specified, using the specified class loader
    ///
    private static void assertGeneratedTypeIsReadyForUseWhileAnotherThreadCompletesItsGeneration(final BiFunction<DynamicEntityClassLoader, String, Class<?>> generate) {
        final var classLoader = new SuspendingClassLoader(Entity.class.getClassLoader());
        final var name = nextTypeName(Entity.class.getName());
        final var generation = CompletableFuture.supplyAsync(() -> generate.apply(classLoader, name));
        assertTrue("The generating thread should have been suspended.", classLoader.awaitSuspension());
        try {
            assertTrue("The type should have been defined.", classLoader.findDefinedClass(name).isPresent());
            assertFalse("The generation should not have completed.", generation.isDone());

            assertCollectionalPropertyIsInitialisedAndSettable(generate.apply(classLoader, name));
        } finally {
            classLoader.resume();
        }
        generation.join();
    }

    private static NewProperty<List> newCollectionalProperty() {
        return create(COLLECTIONAL_PROP, List.class, "Gen Prop", "Generated Propery", new IsPropertyAnnotation(String.class, "--stub-link-property--").newInstance());
    }

    /// Asserts that each new instance of `type` has its own empty list as the value of [#COLLECTIONAL_PROP],
    /// and that setting that property replaces the elements of that list.
    ///
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void assertCollectionalPropertyIsInitialisedAndSettable(final Class<?> type) {
        final var genEntity = entityFactory.newEntity((Class<AbstractEntity>) type);

        assertEquals(new ArrayList<>(), genEntity.get(COLLECTIONAL_PROP));
        final var propVal = genEntity.get(COLLECTIONAL_PROP);
        assertNotSame(entityFactory.newEntity((Class<AbstractEntity>) type).get(COLLECTIONAL_PROP), propVal); // references for different entities must be different

        genEntity.set(COLLECTIONAL_PROP, listOf("item"));
        assertEquals(listOf("item"), genEntity.get(COLLECTIONAL_PROP));
        assertSame(propVal, genEntity.get(COLLECTIONAL_PROP)); // reference must be the same -- the same list is used for collectional properties
    }

    /// A class loader that suspends the thread that performs its first definition of types after the types are defined, before the definition returns.
    /// The suspension lasts until [#resume()] is called, but no longer than [#MAX_WAIT], so that a thread that waits for the definition to complete cannot block a test indefinitely.
    ///
    private static final class SuspendingClassLoader extends DynamicEntityClassLoader {
        private static final Duration MAX_WAIT = Duration.ofSeconds(10);

        static {
            registerAsParallelCapable();
        }

        private final AtomicBoolean firstDefinition = new AtomicBoolean(true);
        private final CountDownLatch suspended = new CountDownLatch(1);
        private final CountDownLatch resumed = new CountDownLatch(1);

        SuspendingClassLoader(final ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Map<String, Class<?>> doDefineClasses(final Map<String, byte[]> typeDefinitions) {
            final var types = super.doDefineClasses(typeDefinitions);
            if (firstDefinition.compareAndSet(true, false)) {
                suspended.countDown();
                awaitUninterruptibly(resumed, MAX_WAIT);
            }
            return types;
        }

        /// Returns whether a thread has been suspended, waiting for it no longer than [#MAX_WAIT].
        ///
        boolean awaitSuspension() {
            return awaitUninterruptibly(suspended, MAX_WAIT);
        }

        void resume() {
            resumed.countDown();
        }
    }

    private static class Worker extends AbstractWorkerForTypeGenerationTests {

        public Worker(final String name, final Phaser phaser) {
            super(name, phaser);
        }

        @Override
        public void doGenTypeWork() throws Exception {
            DynamicEntityClassLoader.getDefault().startModification(Entity.class)
                .addProperties(newCollectionalProperty()) // error 'There is no field delegate$qudc9a0 defined on class...' manifests only for Collection-typed NewProperty properties
                .modifyTypeName(Entity.class.getName() + "WithPredefinedName") // we generate same types with exactly the same name on different threads
                .endModification();
        }

    }

}
