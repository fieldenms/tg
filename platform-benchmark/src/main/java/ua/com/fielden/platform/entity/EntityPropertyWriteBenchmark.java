package ua.com.fielden.platform.entity;

import com.google.inject.Injector;
import org.openjdk.jmh.annotations.*;
import ua.com.fielden.benchmark.EntityModuleWithPropertyFactoryForBenchmarking;
import ua.com.fielden.platform.entity.DynamicPropertyAccess.PropertyWriter;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.reflection.Finder;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;

import static ua.com.fielden.platform.utils.MiscUtilities.mkProperties;

/// Compares ways of writing retrieved values directly to the property fields of an entity, as `EntityFromContainerInstantiator` does when entities are loaded.
///
/// Each operation writes the same 12 properties of one entity:
///
/// - [#propertyWriter_index_per_type] resolves the property index once per entity type, with [DynamicPropertyAccess#propertyWriter(Class)],
///   and looks up the writer by the runtime type of each entity in a [HashMap], as `EntityFromContainerInstantiator` does;
/// - [#propertyWriter_index_per_entity] resolves the property index once per entity, with a new writer for each entity;
/// - [#writeProperty_index_per_property] resolves the property index for every property, with [DynamicPropertyAccess#writeProperty(AbstractEntity, CharSequence, Object)];
/// - [#reflection_cached_fields] looks up a [Field], cached per entity type and property name in a [ClassValue], and writes with [Field#set(Object, Object)].
///
/// Thread count is set with the JMH option `-t`.
/// Each read of the property index cache updates the access time of its entry, so threads that resolve the index of the same entity type write to the same memory.
///
@Fork(value = 2)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class EntityPropertyWriteBenchmark {

    private static final Injector injector = new ApplicationInjectorFactory()
            .add(new EntityModuleWithPropertyFactoryForBenchmarking(mkProperties(Map.of("dynamicPropertyAccess.caching", "enabled"))))
            .getInjector();
    private static final EntityFactory factory = injector.getInstance(EntityFactory.class);
    private static final DynamicPropertyAccess dynamicPropertyAccess = injector.getInstance(DynamicPropertyAccess.class);

    private static final String[] PROPS = {
            "key", "desc", "initDate", "model", "replacedBy", "station",
            "active", "leased", "lastMeterReading", "constValueProp", "calc0", "datePeriod"};

    @State(Scope.Thread)
    public static class BenchmarkState {
        public TgVehicle vehicle;
        public Object[] values;
        public Map<Class<?>, PropertyWriter> writers;

        @Setup(Level.Trial)
        public void setUp() {
            vehicle = factory.newEntity(TgVehicle.class, 1L);
            final var model = factory.newByKey(TgVehicleModel.class, "MODEL1");
            values = new Object[] {
                    "VEH1", "Vehicle 1", new Date(), model, null, null,
                    true, false, BigDecimal.TEN, 42, BigDecimal.ONE, new Date()};
            dynamicPropertyAccess.index(vehicle.getType());
            writers = new HashMap<>();
        }
    }

    @Benchmark
    public TgVehicle propertyWriter_index_per_type(final BenchmarkState state) {
        final var vehicle = state.vehicle;
        final var writer = state.writers.computeIfAbsent(vehicle.getClass(), type -> dynamicPropertyAccess.propertyWriter(typeOf(vehicle)));
        for (int i = 0; i < PROPS.length; i++) {
            writer.write(vehicle, PROPS[i], state.values[i]);
        }
        return vehicle;
    }

    @Benchmark
    public TgVehicle propertyWriter_index_per_entity(final BenchmarkState state) {
        final var vehicle = state.vehicle;
        final var writer = dynamicPropertyAccess.propertyWriter(typeOf(vehicle));
        for (int i = 0; i < PROPS.length; i++) {
            writer.write(vehicle, PROPS[i], state.values[i]);
        }
        return vehicle;
    }

    @Benchmark
    public TgVehicle writeProperty_index_per_property(final BenchmarkState state) {
        final var vehicle = state.vehicle;
        for (int i = 0; i < PROPS.length; i++) {
            dynamicPropertyAccess.writeProperty(vehicle, PROPS[i], state.values[i]);
        }
        return vehicle;
    }

    @Benchmark
    public TgVehicle reflection_cached_fields(final BenchmarkState state) throws IllegalAccessException {
        final var vehicle = state.vehicle;
        for (int i = 0; i < PROPS.length; i++) {
            accessibleField(vehicle.getClass(), PROPS[i]).set(vehicle, state.values[i]);
        }
        return vehicle;
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends AbstractEntity<?>> typeOf(final AbstractEntity<?> entity) {
        return (Class<? extends AbstractEntity<?>>) entity.getClass();
    }

    private static final ClassValue<ConcurrentMap<String, Field>> ACCESSIBLE_FIELDS = new ClassValue<>() {
        @Override
        protected ConcurrentMap<String, Field> computeValue(final Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };

    private static Field accessibleField(final Class<?> type, final String propName) {
        return ACCESSIBLE_FIELDS.get(type).computeIfAbsent(propName, name -> {
            final Field field = Finder.findFieldByName(type, name);
            field.setAccessible(true);
            return field;
        });
    }

}
