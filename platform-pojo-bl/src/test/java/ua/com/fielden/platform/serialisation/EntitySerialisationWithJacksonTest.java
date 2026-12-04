package ua.com.fielden.platform.serialisation;

import com.google.inject.Injector;
import com.google.inject.Module;
import com.google.inject.ProvisionException;
import org.junit.Ignore;
import org.junit.Test;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.exceptions.EntityDefinitionException;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.entity.meta.PropertyDescriptor;
import ua.com.fielden.platform.entity.proxy.EntityProxyContainer;
import ua.com.fielden.platform.entity.proxy.IIdOnlyProxiedEntityTypeCache;
import ua.com.fielden.platform.entity.proxy.StrictProxyException;
import ua.com.fielden.platform.error.Informative;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.error.Warning;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.reflection.AnnotationReflector;
import ua.com.fielden.platform.reflection.Finder;
import ua.com.fielden.platform.security.user.UserSecret;
import ua.com.fielden.platform.serialisation.api.ISerialisationTypeEncoder;
import ua.com.fielden.platform.serialisation.api.ISerialiserEngine;
import ua.com.fielden.platform.serialisation.api.SerialiserEngines;
import ua.com.fielden.platform.serialisation.api.impl.*;
import ua.com.fielden.platform.serialisation.jackson.EntityType;
import ua.com.fielden.platform.serialisation.jackson.entities.*;
import ua.com.fielden.platform.test.CommonEntityTestIocModuleWithPropertyFactory;
import ua.com.fielden.platform.types.Money;
import ua.com.fielden.platform.types.tuples.T2;
import ua.com.fielden.platform.web.utils.PropertyConflict;

import java.math.BigDecimal;
import java.util.*;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.entity.exceptions.EntityDefinitionException.INVISIBLE_IDENTIFYING_PROPERTY_MSG;
import static ua.com.fielden.platform.error.Result.*;
import static ua.com.fielden.platform.serialisation.jackson.entities.FactoryForTestingEntities.INVISIBLE_VALUE;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.DefinersExecutor.definersExecutor;
import static ua.com.fielden.platform.utils.EntityUtils.isCompositeEntity;

/**
 * Unit tests to ensure correct {@link AbstractEntity} descendants serialisation / deserialisation using JACKSON engine.
 *
 * @author TG Team
 *
 */
public class EntitySerialisationWithJacksonTest {

    /// Entity types that are defined incorrectly, with their invisible properties that identify an entity: a key, a key member, a union property.
    private static final Map<Class<? extends AbstractEntity<?>>, String> TYPES_WITH_INVISIBLE_IDENTIFYING_PROPERTIES = Map.of(
            EntityWithInvisibleKeyMember.class, "code",
            EntityWithInvisibleKey.class, "key",
            UnionEntityWithInvisibleProperty.class, "other");

    private final Module module = new CommonEntityTestIocModuleWithPropertyFactory();
    private final Injector injector = new ApplicationInjectorFactory().add(module).getInjector();
    private final Date testingDate = new Date();
    private final FactoryForTestingEntities factory = new FactoryForTestingEntities(injector.getInstance(EntityFactory.class), testingDate);
    private final ISerialiserEngine jacksonSerialiser = Serialiser.createSerialiserWithJackson(factory.getFactory(), createClassProvider(), createSerialisationTypeEncoder(), createIdOnlyProxiedEntityTypeCache()).getEngine(SerialiserEngines.JACKSON);
    private final ISerialiserEngine jacksonDeserialiser = Serialiser.createSerialiserWithJackson(factory.getFactory(), createClassProvider(), createSerialisationTypeEncoder(), createIdOnlyProxiedEntityTypeCache()).getEngine(SerialiserEngines.JACKSON);

    private IIdOnlyProxiedEntityTypeCache createIdOnlyProxiedEntityTypeCache() {
        return new IdOnlyProxiedEntityTypeCacheForTests();
    }

    private ISerialisationTypeEncoder createSerialisationTypeEncoder() {
        return new SerialisationTypeEncoder();
    }

    private ProvidedSerialisationClassProvider createClassProvider() {
        return new ProvidedSerialisationClassProvider(
                EmptyEntity.class,
                EntityWithBigDecimal.class,
                EntityWithInteger.class,
                EntityWithString.class,
                EntityWithMetaProperty.class,
                EntityWithKeyMemberInvisibleInCentres.class,
                EntityWithInvisibleDesc.class,
                EntityWithDescInvisibleInCentres.class,
                UnionMemberOpen.class,
                UnionMemberReserved.class,
                UnionEntityWithCommonProperties.class,
                UnionEntityWithPropertyInvisibleInCentres.class,
                EntityWithBoolean.class,
                EntityWithDate.class,
                EntityWithOtherEntity.class,
                EntityWithSameEntity.class,
                OtherEntity.class,
                Entity1WithEntity2.class,
                Entity2WithEntity1.class,
                EntityWithSetOfEntities.class,
                EntityWithListOfEntities.class,
                EntityWithMapOfEntities.class,
                EntityWithPolymorphicProp.class,
                EntityWithDefiner.class,
                // BaseEntity.class,
                SubBaseEntity1.class,
                SubBaseEntity2.class,
                EntityWithCompositeKey.class,
                EntityWithSingleMemberCompositeKey.class,
                EntityWithMoney.class,
                EntityWithPolymorphicAEProp.class,
                PropertyDescriptor.class,
                UserSecret.class);
    }

    @Test
    public void null_entity_should_be_restored() {
        final EmptyEntity entity = factory.createNullEmptyEntity();
        final EmptyEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EmptyEntity.class);

        assertNull("Entity has not been deserialised successfully.", restoredEntity);
    }

    @Test
    public void empty_entity_should_be_restored() {
        final EmptyEntity entity = factory.createSimpleEmptyEntity();

        final EmptyEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EmptyEntity.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect id.", Long.valueOf(1L), restoredEntity.getId());
        assertEquals("Incorrect version.", Long.valueOf(0L), restoredEntity.getVersion());

        assertEquals("Incorrect key.", "key", restoredEntity.getKey());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty(AbstractEntity.KEY).isChangedFromOriginal());
        assertFalse("Incorrect key dirtiness.", restoredEntity.getProperty(AbstractEntity.KEY).isDirty());

        assertEquals("Incorrect desc.", "description", restoredEntity.getDesc());
        assertFalse("Incorrect desc ChangedFromOriginal.", restoredEntity.getProperty(AbstractEntity.DESC).isChangedFromOriginal());
        assertFalse("Incorrect desc dirtiness.", restoredEntity.getProperty(AbstractEntity.DESC).isDirty());
    }

    @Test
    public void empty_entity_with_null_id_should_be_restored() {
        final EmptyEntity entity = factory.createEmptyEntityWithNoId();
        final EmptyEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EmptyEntity.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect id.", null, restoredEntity.getId());
        assertEquals("Incorrect version.", Long.valueOf(0L), restoredEntity.getVersion());

        assertEquals("Incorrect key.", "key", restoredEntity.getKey());
        assertTrue("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty(AbstractEntity.KEY).isChangedFromOriginal());
        assertTrue("Incorrect key dirtiness.", restoredEntity.getProperty(AbstractEntity.KEY).isDirty());

        assertEquals("Incorrect desc.", "description", restoredEntity.getDesc());
        assertTrue("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty(AbstractEntity.DESC).isChangedFromOriginal());
        assertTrue("Incorrect desc dirtiness.", restoredEntity.getProperty(AbstractEntity.DESC).isDirty());
    }

    @Test
    public void empty_entity_with_null_key_should_be_restored() {
        final EmptyEntity entity = factory.createEmptyEntityWithNoKey();
        final EmptyEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EmptyEntity.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect id.", Long.valueOf(1L), restoredEntity.getId());
        assertEquals("Incorrect version.", Long.valueOf(0L), restoredEntity.getVersion());

        assertEquals("Incorrect key.", null, restoredEntity.getKey());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty(AbstractEntity.KEY).isChangedFromOriginal());
        assertFalse("Incorrect key dirtiness.", restoredEntity.getProperty(AbstractEntity.KEY).isDirty());

        assertEquals("Incorrect desc.", "description", restoredEntity.getDesc());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty(AbstractEntity.DESC).isChangedFromOriginal());
        assertFalse("Incorrect desc dirtiness.", restoredEntity.getProperty(AbstractEntity.DESC).isDirty());
    }

    @Test
    public void empty_entity_with_null_desc_should_be_restored() {
        final EmptyEntity entity = factory.createEmptyEntityWithNoDescription();
        final EmptyEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EmptyEntity.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect id.", Long.valueOf(1L), restoredEntity.getId());
        assertEquals("Incorrect version.", Long.valueOf(0L), restoredEntity.getVersion());

        assertEquals("Incorrect key.", "key", restoredEntity.getKey());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty(AbstractEntity.KEY).isChangedFromOriginal());
        assertFalse("Incorrect key dirtiness.", restoredEntity.getProperty(AbstractEntity.KEY).isDirty());

        assertEquals("Incorrect desc.", null, restoredEntity.getDesc());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty(AbstractEntity.DESC).isChangedFromOriginal());
        assertFalse("Incorrect desc dirtiness.", restoredEntity.getProperty(AbstractEntity.DESC).isDirty());
    }

    @Test
    public void entity_with_big_decimal_prop_should_be_restored() {
        final EntityWithBigDecimal entity = factory.createEntityWithBigDecimal();

        final EntityWithBigDecimal restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithBigDecimal.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals("Incorrect prop.", BigDecimal.TEN, restoredEntity.getProp());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_prop_should_be_restored_and_have_observable_property() {
        final EntityWithBigDecimal entity = factory.createEntityWithBigDecimal();

        final EntityWithBigDecimal restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithBigDecimal.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", BigDecimal.TEN, restoredEntity.getProp());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());

        restoredEntity.setProp(BigDecimal.ONE);
    }

    @Test
    public void arrays_as_list_of_entities_should_be_restored() {
        final EntityWithInteger entity1 = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key1", "description");
        final EntityWithInteger entity2 = factory.getFactory().newEntity(EntityWithInteger.class, 2L, "key2", "description");
        final List<EntityWithInteger> entities = Arrays.asList(entity1, entity2);
        final List<EntityWithInteger> restoredEntities = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entities), ArrayList.class);

        assertNotNull("Entities have not been deserialised successfully.", restoredEntities);
        assertEquals("Incorrect prop.", 2, restoredEntities.size());
        assertFalse("Restored entity should not be the same entity.", entity1 == restoredEntities.get(0));
        assertFalse("Restored entity should not be the same entity.", entity2 == restoredEntities.get(1));
        assertEquals("Restored entity should be equal.", entity1, restoredEntities.get(0));
        assertEquals("Restored entity should be equal.", entity2, restoredEntities.get(1));
    }

    @Test
    public void list_of_entities_should_be_restored() {
        final EntityWithInteger entity1 = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key1", "description");
        final EntityWithInteger entity2 = factory.getFactory().newEntity(EntityWithInteger.class, 2L, "key2", "description");
        final List<EntityWithInteger> entities = new ArrayList<>(); // Arrays.asList(entity1, entity2);
        entities.add(entity1);
        entities.add(entity2);
        final List<EntityWithInteger> restoredEntities = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entities), ArrayList.class);

        assertNotNull("Entities have not been deserialised successfully.", restoredEntities);
        assertEquals("Incorrect prop.", 2, restoredEntities.size());
        assertFalse("Restored entity should not be the same entity.", entity1 == restoredEntities.get(0));
        assertFalse("Restored entity should not be the same entity.", entity2 == restoredEntities.get(1));
        assertEquals("Restored entity should be equal.", entity1, restoredEntities.get(0));
        assertEquals("Restored entity should be equal.", entity2, restoredEntities.get(1));
    }

    @Test
    @Ignore
    public void list_of_entities_under_map_should_be_restored() {
        final EntityWithInteger entity0 = factory.getFactory().newEntity(EntityWithInteger.class, 0L, "key0", "description");
        final EntityWithInteger entity1 = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key1", "description");
        final EntityWithInteger entity2 = factory.getFactory().newEntity(EntityWithInteger.class, 2L, "key2", "description");
        final List<EntityWithInteger> entities = new ArrayList<>(); // Arrays.asList(entity1, entity2);
        entities.add(entity1);
        entities.add(entity2);

        final ArrayList<Object> outerList = new ArrayList<>();
        outerList.add(entity0);

        final LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put("entities", entities);

        outerList.add(map);

        final byte[] serialised = jacksonSerialiser.serialise(outerList);

        // TODO please complete this example by adding here generated entities under map and wrap it in result

        final ArrayList<Object> restoredOuterList = jacksonDeserialiser.deserialise(serialised, ArrayList.class);
        final LinkedHashMap<String, Object> restoredMap = (LinkedHashMap<String, Object>) restoredOuterList.get(1);
        final List<EntityWithInteger> restoredEntities = (List<EntityWithInteger>) restoredMap.get("entities");

        assertNotNull("Entities have not been deserialised successfully.", restoredEntities);
        assertEquals("Incorrect prop.", 2, restoredEntities.size());
        assertFalse("Restored entity should not be the same entity.", entity1 == restoredEntities.get(0));
        assertFalse("Restored entity should not be the same entity.", entity2 == restoredEntities.get(1));
        assertEquals("Restored entity should be equal.", entity1, restoredEntities.get(0));
        assertEquals("Restored entity should be equal.", entity2, restoredEntities.get(1));
    }

    @Test
    public void successfull_result_with_list_of_entities_should_be_restored() {
        final EntityWithInteger entity1 = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key1", "description");
        final EntityWithInteger entity2 = factory.getFactory().newEntity(EntityWithInteger.class, 2L, "key2", "description");
        final List<EntityWithInteger> entities = new ArrayList<>(); // Arrays.asList(entity1, entity2);
        entities.add(entity1);
        entities.add(entity2);

        final Result result = successful(entities);
        final Result restoredResult = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(result), Result.class);

        final List<EntityWithInteger> restoredEntities = (List<EntityWithInteger>) restoredResult.getInstance();

        assertNotNull("Restored result could not be null.", restoredResult);
        assertTrue("Restored result should be successful.", restoredResult.isSuccessful());
        assertTrue("Restored result should be successful without warning.", restoredResult.isSuccessfulWithoutWarning());
        assertNull("Restored result should not have exception.", restoredResult.getEx());
        assertNotNull("Restored result should have message.", restoredResult.getMessage());
        assertNotNull("Restored result should have instance.", restoredResult.getInstance());

        assertNotNull("Entities have not been deserialised successfully.", restoredEntities);
        assertEquals("Incorrect prop.", 2, restoredEntities.size());
        assertFalse("Restored entity should not be the same entity.", entity1 == restoredEntities.get(0));
        assertFalse("Restored entity should not be the same entity.", entity2 == restoredEntities.get(1));
        assertEquals("Restored entity should be equal.", entity1, restoredEntities.get(0));
        assertEquals("Restored entity should be equal.", entity2, restoredEntities.get(1));
    }

    @Test
    public void successfull_result_with_arrays_as_list_of_entities_should_be_restored() {
        final EntityWithInteger entity1 = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key1", "description");
        final EntityWithInteger entity2 = factory.getFactory().newEntity(EntityWithInteger.class, 2L, "key2", "description");
        final List<EntityWithInteger> entities = Arrays.asList(entity1, entity2);

        final Result result = successful(entities);
        final Result restoredResult = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(result), Result.class);

        final List<EntityWithInteger> restoredEntities = (List<EntityWithInteger>) restoredResult.getInstance();

        assertNotNull("Restored result could not be null.", restoredResult);
        assertTrue("Restored result should be successful.", restoredResult.isSuccessful());
        assertTrue("Restored result should be successful without warning.", restoredResult.isSuccessfulWithoutWarning());
        assertNull("Restored result should not have exception.", restoredResult.getEx());
        assertNotNull("Restored result should have message.", restoredResult.getMessage());
        assertNotNull("Restored result should have instance.", restoredResult.getInstance());

        assertNotNull("Entities have not been deserialised successfully.", restoredEntities);
        assertEquals("Incorrect prop.", 2, restoredEntities.size());
        assertFalse("Restored entity should not be the same entity.", entity1 == restoredEntities.get(0));
        assertFalse("Restored entity should not be the same entity.", entity2 == restoredEntities.get(1));
        assertEquals("Restored entity should be equal.", entity1, restoredEntities.get(0));
        assertEquals("Restored entity should be equal.", entity2, restoredEntities.get(1));
    }

    @Test
    public void entity_with_integer_prop_should_be_restored() {
        final EntityWithInteger entity = factory.createEntityWithInteger();
        final EntityWithInteger restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithInteger.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", Integer.valueOf(23), restoredEntity.getProp());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_string_prop_should_be_restored() {
        final EntityWithString entity = factory.createEntityWithString();
        final EntityWithString restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithString.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "okay", restoredEntity.getProp());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    /////////////////////////////// MetaProperty restoration ///////////////////////////////
    @Test
    public void entity_with_non_editable_prop_should_be_restored() {
        final EntityWithString entity = factory.createEntityWithStringNonEditable();
        final EntityWithString restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithString.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "okay", restoredEntity.getProp());
        assertFalse("Incorrect key ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
        assertFalse("Incorrect prop editability.", restoredEntity.getProperty("prop").isEditable());
    }

    @Test
    public void entity_with_changedFromOriginal_prop_should_be_restored_and_its_original_value_properly_restored_too() {
        final EntityWithSameEntity entity = factory.createEntityWithSameEntityThatIsChangedFromOriginal();
        assertEquals("Incorrect prop.", "key3", entity.getProp().getKey());
        assertEquals("Incorrect validity.", true, entity.<EntityWithSameEntity>getProperty("prop").isValid());
        assertEquals("Incorrect isChangedFromOriginal.", true, entity.<EntityWithSameEntity>getProperty("prop").isChangedFromOriginal());
        assertEquals("Incorrect dirtiness.", true, entity.<EntityWithSameEntity>getProperty("prop").isChangedFromOriginal());
        assertEquals("Incorrect original prop.", "key2", entity.<EntityWithSameEntity>getProperty("prop").getOriginalValue().getKey());

        final EntityWithSameEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithSameEntity.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "key3", restoredEntity.getProp().getKey());
        assertEquals("Incorrect validity.", true, restoredEntity.<EntityWithSameEntity>getProperty("prop").isValid());
        assertEquals("Incorrect isChangedFromOriginal.", true, restoredEntity.<EntityWithSameEntity>getProperty("prop").isChangedFromOriginal());
        assertEquals("Incorrect dirtiness.", true, restoredEntity.<EntityWithSameEntity>getProperty("prop").isChangedFromOriginal());
        assertEquals("Incorrect original prop.", "key2", restoredEntity.<EntityWithSameEntity>getProperty("prop").getOriginalValue().getKey());
    }

    @Test
    public void entity_with_required_prop_should_be_restored() {
        final EntityWithString entity = factory.createEntityWithStringRequired();
        final EntityWithString restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithString.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "okay", restoredEntity.getProp());
        assertTrue("Incorrect prop requiredness.", restoredEntity.getProperty("prop").isRequired());
    }

    /**
     * Asserts meta-prop values.
     *
     * @param metaProp
     * @param valResultType
     * @param valResultMessage
     * @param value
     * @param originalValue
     * @param prevValue
     * @param lastInvalidValue
     * @param lastAttemptedValue
     * @param dirty
     * @param valueChangeCount
     * @param assigned
     * @param editable
     * @param required
     * @param visible
     */
    private static void checkMetaValues(
        final MetaProperty<Object> metaProp,
        final Class<? extends Result> valResultType, // PropertyConflict, Result, 'null' if successful without warning, or Warning if successful with warning
        final String valResultMessage,
        final Object value,
        final Object originalValue,
        final Object prevValue,
        final Object lastInvalidValue,
        final Object lastAttemptedValue,
        final boolean dirty,
        final int valueChangeCount,
        final boolean assigned,
        final boolean editable,
        final boolean required,
        final boolean visible
    ) {
        final Result actualValResult = metaProp.isValid() ? metaProp.getFirstValidResult() : metaProp.getFirstFailure();
        if (valResultType == null) {
            assertNull(actualValResult);
        } else {
            assertNotNull(actualValResult);
            assertEquals(valResultType, actualValResult.getClass());
            assertEquals(valResultMessage, actualValResult.getMessage());
        }
        assertValueEquals(value, metaProp.getValue());
        assertValueEquals(originalValue, metaProp.getOriginalValue());
        assertValueEquals(prevValue, metaProp.getPrevValue());
        assertValueEquals(lastInvalidValue, metaProp.getLastInvalidValue());
        assertValueEquals(lastAttemptedValue, metaProp.getLastAttemptedValue());

        if (value == originalValue) {
            assertTrue(metaProp.getValue() == metaProp.getOriginalValue());
        }
        if (value == prevValue) {
            assertTrue(metaProp.getValue() == metaProp.getPrevValue());
        }
        if (originalValue == prevValue) {
            assertTrue(metaProp.getOriginalValue() == metaProp.getPrevValue());
        }

        assertEquals(dirty, metaProp.isDirty());
        assertEquals(valueChangeCount, metaProp.getValueChangeCount());
        assertEquals(assigned, metaProp.isAssigned());
        assertEquals(editable, metaProp.isEditable());
        assertEquals(required, metaProp.isRequired());
        assertEquals(visible, metaProp.isVisible());
    }

    /**
     * Asserts value equality considering id-only-proxy values.
     *
     * @param value1
     * @param value2
     */
    private static void assertValueEquals(final Object value1, final Object value2) {
        if (isIdOnlyProxiedEntity(value1) || isIdOnlyProxiedEntity(value2)) {
            assertEquals(valueId(value1), valueId(value2));
        } else {
            assertEquals(value1, value2);
        }
    }

    private static boolean isIdOnlyProxiedEntity(final Object value) {
        return value instanceof AbstractEntity && ((AbstractEntity<?>) value).isIdOnlyProxy();
    }
    private static Long valueId(final Object value) {
        return value instanceof AbstractEntity ? ((AbstractEntity<?>) value).getId() : null;
    }

    @Test
    public void meta_property_for_new_entity_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropForNewEntity();
        final String value = null;
        final String originalValue = null;
        checkMetaValues(entity.getProperty("prop"), null, null, value, originalValue, originalValue, null, originalValue, true, 0, false, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), null, null, value, originalValue, originalValue, null, originalValue, true, 0, false, true, false, true);
    }

    @Test
    public void meta_property_failure_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropWithFailure();
        final String value = "Ok";
        final String invalidValue = "Not Ok";
        checkMetaValues(entity.getProperty("prop"), Result.class, "Custom failure.", value, value, value, invalidValue, invalidValue, false, 0, true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), Result.class, "Custom failure.", value, value, value, invalidValue, invalidValue, false, 0, true, true, false, true);
    }

    @Test
    public void meta_property_without_failure_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropWithoutFailure();
        final String value = "Ok Ok";
        final String originalValue = "Ok";
        checkMetaValues(entity.getProperty("prop"), null, null, value, originalValue, originalValue, null, value, true, 1, true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), null, null, value, originalValue, originalValue, null, value, true, 1, true, true, false, true);
    }

    @Test
    public void meta_property_warning_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropWithWarning();
        final String value = "Ok Ok Warn";
        final String originalValue = "Ok";
        final String prevValue = "Ok Ok";
        checkMetaValues(entity.getProperty("prop"), Warning.class, "Custom warning.", value, originalValue, prevValue, null, value, true, 2, true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), Warning.class, "Custom warning.", value, originalValue, prevValue, null, value, true, 2, true, true, false, true);
    }

    @Test
    public void meta_property_informative_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropWithInformative();
        final String value = "Ok Ok Info";
        final String originalValue = "Ok";
        final String prevValue = "Ok Ok";
        checkMetaValues(entity.getProperty("prop"), Informative.class, "Custom information.", value, originalValue, prevValue, null, value, true, 2, true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), Informative.class, "Custom information.", value, originalValue, prevValue, null, value, true, 2, true, true, false, true);
    }

    @Test
    public void meta_property_that_became_required_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropWithWarningAndBecameRequired();
        final String value = "Ok Ok Warn";
        final String originalValue = "Ok";
        final String prevValue = "Ok Ok";
        checkMetaValues(entity.getProperty("prop"), Warning.class, "Custom warning.", value, originalValue, prevValue, null, value, true, 2, true, true, true, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), Warning.class, "Custom warning.", value, originalValue, prevValue, null, value, true, 2, true, true, true, true);
    }

    @Test
    public void meta_property_with_info_that_became_required_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropWithInformativeAndBecameRequired();
        final String value = "Ok Ok Info";
        final String originalValue = "Ok";
        final String prevValue = "Ok Ok";
        checkMetaValues(entity.getProperty("prop"), Informative.class, "Custom information.", value, originalValue, prevValue, null, value, true, 2, true, true, true, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), Informative.class, "Custom information.", value, originalValue, prevValue, null, value, true, 2, true, true, true, true);
    }

    @Test
    public void meta_property_that_became_required_and_was_made_empty_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropThatBecameRequiredAndWasMadeEmpty();
        final String value = "Ok Ok Warn";
        final String originalValue = "Ok";
        final String prevValue = "Ok Ok";
        final String reqValidationMessage = "Required property [Prop] is not specified for entity [Entity With Meta Property].";
        checkMetaValues(entity.getProperty("prop"), Result.class, reqValidationMessage, value, originalValue, prevValue, null, null, true, 2, true, true, true, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), Result.class, reqValidationMessage, value, originalValue, prevValue, null, null, true, 2, true, true, true, true);
    }

    @Test
    public void revalidated_meta_property_that_became_non_required_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropThatBecameNonRequiredAgain();
        final String value = null;
        final String originalValue = "Ok";
        final String prevValue = "Ok Ok Warn";
        checkMetaValues(entity.getProperty("prop"), null, null, value, originalValue, prevValue, null, null, true, 3, true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), null, null, value, originalValue, prevValue, null, null, true, 3, true, true, false, true);
    }

    @Test
    public void required_meta_property_that_became_non_required_restores() {
        final AbstractEntity<?> entity = factory.createRequiredMetaPropThatBecameNonRequired();
        final String value = "Ok";
        checkMetaValues(entity.getProperty("requiredProp"), null, null, value, value, value, null, value, false, 0, true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("requiredProp"), null, null, value, value, value, null, value, false, 0, true, true, false, true);
    }

    @Test
    public void non_editable_meta_property_that_became_editable_restores() {
        final AbstractEntity<?> entity = factory.createNonEditableMetaPropThatBecameEditable();
        final String value = "Ok";
        checkMetaValues(entity.getProperty("nonEditableProp"), null, null, value, value, value, null, value, false, 0, true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("nonEditableProp"), null, null, value, value, value, null, value, false, 0, true, true, false, true);
    }

    @Test
    public void invisible_property_is_not_serialised_for_an_instrumented_entity() {
        final EntityWithMetaProperty entity = factory.createEntityWithInvisibleProps(1L);
        assertEquals(INVISIBLE_VALUE, entity.getInvisibleProp());

        final String json = new String(jacksonSerialiser.serialise(entity), UTF_8);
        assertFalse("The value of an invisible property should not be serialised.", json.contains(INVISIBLE_VALUE));
        assertFalse("An invisible property should not be serialised, including its meta-information.", json.contains("invisibleProp"));
        assertTrue("Other properties should be serialised.", json.contains("\"requiredProp\""));
    }

    @Test
    public void invisible_property_is_not_serialised_for_an_uninstrumented_entity() {
        final EntityWithMetaProperty entity = factory.createUninstrumentedEntityWithInvisibleProps(1L);
        assertEquals(INVISIBLE_VALUE, entity.getInvisibleProp());

        final String json = new String(jacksonSerialiser.serialise(entity), UTF_8);
        assertFalse("The value of an invisible property should not be serialised.", json.contains(INVISIBLE_VALUE));
        assertFalse("An invisible property should not be serialised.", json.contains("invisibleProp"));
        assertTrue("Other properties should be serialised.", json.contains("\"requiredProp\""));
    }

    @Test
    public void property_that_is_invisible_in_centres_only_is_serialised_and_restored() {
        for (final EntityWithMetaProperty entity : List.of(factory.createEntityWithInvisibleProps(1L), factory.createUninstrumentedEntityWithInvisibleProps(1L))) {
            final byte[] serialised = jacksonSerialiser.serialise(entity);
            assertTrue(new String(serialised, UTF_8).contains("\"invisibleInCentresProp\":\"Ok\""));

            final EntityWithMetaProperty restoredEntity = jacksonDeserialiser.deserialise(serialised, EntityWithMetaProperty.class);
            assertEquals("Ok", restoredEntity.getInvisibleInCentresProp());
        }
    }

    @Test
    public void meta_property_is_not_visible_for_an_invisible_property_and_visible_for_a_property_that_is_invisible_in_centres_only() {
        final EntityWithMetaProperty entity = factory.createEntityWithInvisibleProps(1L);
        assertFalse(entity.getProperty("invisibleProp").isVisible());
        assertTrue(entity.getProperty("invisibleInCentresProp").isVisible());
    }

    @Test
    public void invisible_property_of_a_persisted_entity_is_proxied_upon_deserialisation() {
        for (final EntityWithMetaProperty entity : List.of(factory.createEntityWithInvisibleProps(1L), factory.createUninstrumentedEntityWithInvisibleProps(1L))) {
            final EntityWithMetaProperty restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithMetaProperty.class);

            assertTrue(restoredEntity.proxiedPropertyNames().contains("invisibleProp"));
            assertThrows(StrictProxyException.class, restoredEntity::getInvisibleProp);
            assertFalse(restoredEntity.proxiedPropertyNames().contains("invisibleInCentresProp"));
        }
    }

    @Test
    public void invisible_property_of_a_new_entity_has_no_value_upon_deserialisation_and_can_be_assigned() {
        for (final EntityWithMetaProperty entity : List.of(factory.createEntityWithInvisibleProps(null), factory.createUninstrumentedEntityWithInvisibleProps(null))) {
            final EntityWithMetaProperty restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithMetaProperty.class);

            assertFalse(restoredEntity.proxiedPropertyNames().contains("invisibleProp"));
            assertNull(restoredEntity.getInvisibleProp());
            assertEquals("Assigned", restoredEntity.setInvisibleProp("Assigned").getInvisibleProp());
        }
    }

    @Test
    public void value_supplied_for_an_invisible_property_is_ignored_upon_deserialisation() {
        final String visiblePropWithValue = "\"invisibleInCentresProp\":\"Ok\"";
        final String suppliedValue = "Supplied";
        for (final EntityWithMetaProperty entity : List.of(factory.createEntityWithInvisibleProps(null), factory.createUninstrumentedEntityWithInvisibleProps(null),
                                                         factory.createEntityWithInvisibleProps(1L), factory.createUninstrumentedEntityWithInvisibleProps(1L))) {
            final String json = new String(jacksonSerialiser.serialise(entity), UTF_8);
            assertTrue(json.contains(visiblePropWithValue));
            final String jsonWithSuppliedValue = json.replace(visiblePropWithValue, "\"invisibleProp\":\"%s\",\"invisibleProp@\":{\"_visible\":true},%s".formatted(suppliedValue, visiblePropWithValue));

            final EntityWithMetaProperty restoredEntity = jacksonDeserialiser.deserialise(jsonWithSuppliedValue.getBytes(UTF_8), EntityWithMetaProperty.class);
            assertEquals("Ok", restoredEntity.getInvisibleInCentresProp());
            if (restoredEntity.isPersisted()) {
                assertThrows(StrictProxyException.class, restoredEntity::getInvisibleProp);
            } else {
                assertNull(restoredEntity.getInvisibleProp());
                if (restoredEntity.isInstrumented()) {
                    assertFalse(restoredEntity.getProperty("invisibleProp").isVisible());
                }
            }
        }
    }

    @Test
    public void type_information_for_clients_does_not_include_invisible_properties() {
        final EntityType typeInfo = ((TgJackson) jacksonSerialiser).getTypeTable().get(EntityWithMetaProperty.class.getName());
        assertNotNull(typeInfo);
        assertFalse(typeInfo.get_props().containsKey("invisibleProp"));
        assertTrue(typeInfo.get_props().containsKey("invisibleInCentresProp"));
        assertTrue(typeInfo.get_props().containsKey("requiredProp"));
    }

    @Test
    public void entity_type_with_an_invisible_key_or_key_member_or_union_property_cannot_be_instantiated() {
        for (final var typeAndProp : TYPES_WITH_INVISIBLE_IDENTIFYING_PROPERTIES.entrySet()) {
            final Class<? extends AbstractEntity<?>> entityType = typeAndProp.getKey();
            for (final Long id : Arrays.asList(null, 1L)) {
                // The definition of an entity is verified when Guice provides its meta-property factory, hence the wrapping exception.
                final var ex = assertThrows(ProvisionException.class, () -> factory.getFactory().newEntity(entityType, id));
                assertTrue(ex.getCause() instanceof EntityDefinitionException);
                assertEquals(INVISIBLE_IDENTIFYING_PROPERTY_MSG.formatted(typeAndProp.getValue(), entityType.getName()), ex.getCause().getMessage());
            }
        }
    }

    /// The verification of every instantiated entity is relaxed without strict model verification, which is the mode of deployment.
    ///
    @Test
    public void entity_type_with_an_invisible_key_or_key_member_or_union_property_can_be_instantiated_without_strict_model_verification() {
        AbstractEntity.useNonStrictModelVerification();
        try {
            for (final var entityType : TYPES_WITH_INVISIBLE_IDENTIFYING_PROPERTIES.keySet()) {
                assertNotNull(factory.getFactory().newEntity(entityType, 1L));
            }
        } finally {
            AbstractEntity.useStrictModelVerification();
        }
    }

    /// An entity that is not instrumented has no meta-properties, so its definition is not verified upon instantiation.
    /// Such entities are serialised too (e.g., the entities of an entity centre), which is why a serialiser verifies the types it is created for.
    ///
    @Test
    public void serialiser_cannot_be_created_for_an_entity_type_with_an_invisible_key_or_key_member_or_union_property() {
        for (final var typeAndProp : TYPES_WITH_INVISIBLE_IDENTIFYING_PROPERTIES.entrySet()) {
            final Class<? extends AbstractEntity<?>> entityType = typeAndProp.getKey();
            assertNotNull(EntityFactory.newPlainEntity(entityType, 1L));
            assertSerialiserCannotBeCreated(entityType, typeAndProp.getValue());
        }
    }

    /// A serialiser verifies an entity type once, when an application starts, so this does not depend on the mode of model verification.
    ///
    @Test
    public void serialiser_cannot_be_created_for_an_entity_type_with_an_invisible_key_or_key_member_or_union_property_without_strict_model_verification() {
        AbstractEntity.useNonStrictModelVerification();
        try {
            TYPES_WITH_INVISIBLE_IDENTIFYING_PROPERTIES.forEach(this::assertSerialiserCannotBeCreated);
        } finally {
            AbstractEntity.useStrictModelVerification();
        }
    }

    private void assertSerialiserCannotBeCreated(final Class<? extends AbstractEntity<?>> entityType, final String invisibleKeyProperty) {
        final var ex = assertThrows(EntityDefinitionException.class, () -> Serialiser.createSerialiserWithJackson(
                factory.getFactory(),
                new ProvidedSerialisationClassProvider(entityType),
                createSerialisationTypeEncoder(),
                createIdOnlyProxiedEntityTypeCache()));
        assertEquals(INVISIBLE_IDENTIFYING_PROPERTY_MSG.formatted(invisibleKeyProperty, entityType.getName()), ex.getMessage());
    }

    @Test
    public void key_member_that_is_invisible_in_centres_only_is_part_of_the_composite_key_for_clients_and_is_restored() {
        final EntityType typeInfo = ((TgJackson) jacksonSerialiser).getTypeTable().get(EntityWithKeyMemberInvisibleInCentres.class.getName());
        assertNotNull(typeInfo);
        assertEquals(List.of("name", "code"), typeInfo.get_compositeKeyNames());
        assertTrue(typeInfo.get_props().containsKey("code"));

        final EntityWithKeyMemberInvisibleInCentres entity = factory.getFactory().newEntity(EntityWithKeyMemberInvisibleInCentres.class, 1L);
        entity.beginInitialising();
        entity.setName("Name1").setCode("Code1");
        definersExecutor().execute(entity);

        final var restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithKeyMemberInvisibleInCentres.class);
        assertTrue(restoredEntity.proxiedPropertyNames().isEmpty());
        assertEquals("Code1", restoredEntity.getCode());
        // The key of a restored entity is complete, so the entity can be represented, compared and hashed.
        assertEquals("Name1 Code1", restoredEntity.toString());
        assertEquals(entity, restoredEntity);
        assertEquals(entity.hashCode(), restoredEntity.hashCode());
        assertEquals(0, restoredEntity.compareTo(entity));
    }

    @Test
    public void union_property_that_is_invisible_in_centres_only_is_known_to_clients_and_is_restored_as_the_active_one() {
        final EntityType typeInfo = ((TgJackson) jacksonSerialiser).getTypeTable().get(UnionEntityWithPropertyInvisibleInCentres.class.getName());
        assertNotNull(typeInfo);
        assertEquals(List.of("open", "reserved"), typeInfo.get_unionProps());
        assertTrue(typeInfo.get_props().containsKey("reserved"));

        final UnionMemberReserved reserved = factory.getFactory().newEntity(UnionMemberReserved.class, 2L);
        reserved.beginInitialising();
        reserved.setKey("Reserved1");
        definersExecutor().execute(reserved);
        final UnionEntityWithPropertyInvisibleInCentres union = factory.getFactory().newEntity(UnionEntityWithPropertyInvisibleInCentres.class);
        union.setUnionProperty(reserved);
        assertEquals("reserved", union.activePropertyName());

        final var restoredUnion = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(union), UnionEntityWithPropertyInvisibleInCentres.class);
        assertEquals("reserved", restoredUnion.activePropertyName());
        assertEquals(reserved, restoredUnion.activeEntity());
        // A restored union entity has its active entity, so it can be identified, represented, compared and hashed.
        assertEquals(Long.valueOf(2L), restoredUnion.getId());
        assertEquals("Reserved1", restoredUnion.getKey());
        assertEquals(union, restoredUnion);
        assertEquals(union.hashCode(), restoredUnion.hashCode());
    }

    /// A client reads a common property of a union entity from its active entity, which may be of any member type.
    /// So the type information for a union names only the common properties that every member makes available to clients.
    ///
    @Test
    public void type_information_for_a_union_does_not_include_common_properties_that_are_invisible_in_any_union_member() {
        // The server-side logic (e.g., EQL) treats all of them as common properties.
        assertEquals(Set.of("key", "shared", "mixed", "mixedInCentres", "hidden"), AbstractUnionEntity.commonProperties(UnionEntityWithCommonProperties.class));

        final EntityType typeInfo = ((TgJackson) jacksonSerialiser).getTypeTable().get(UnionEntityWithCommonProperties.class.getName());
        assertNotNull(typeInfo);
        assertEquals(List.of("open", "reserved"), typeInfo.get_unionProps());
        assertEquals(Set.of("key", "shared", "mixedInCentres"), Set.copyOf(typeInfo.get_unionCommonProps()));
        assertEquals(Set.of("open", "reserved", "key", "shared", "mixedInCentres"), typeInfo.get_props().keySet());
    }

    @Test
    public void common_property_that_clients_know_is_available_through_a_restored_union_whichever_member_is_active() {
        final UnionMemberOpen open = factory.getFactory().newEntity(UnionMemberOpen.class, 1L);
        open.beginInitialising();
        open.setKey("Open1");
        open.setShared("Shared1").setMixed("Mixed1").setHidden(INVISIBLE_VALUE);
        definersExecutor().execute(open);
        final UnionMemberReserved reserved = factory.getFactory().newEntity(UnionMemberReserved.class, 2L);
        reserved.beginInitialising();
        reserved.setKey("Reserved1");
        reserved.setShared("Shared2").setMixed(INVISIBLE_VALUE).setHidden(INVISIBLE_VALUE);
        definersExecutor().execute(reserved);

        for (final var activeEntityAndShared : List.of(t2(open, "Shared1"), t2(reserved, "Shared2"))) {
            final UnionEntityWithCommonProperties union = factory.getFactory().newEntity(UnionEntityWithCommonProperties.class);
            union.setUnionProperty(activeEntityAndShared._1);

            final byte[] serialised = jacksonSerialiser.serialise(union);
            assertFalse(new String(serialised, UTF_8).contains(INVISIBLE_VALUE));
            final var restoredUnion = jacksonDeserialiser.deserialise(serialised, UnionEntityWithCommonProperties.class);
            assertEquals(activeEntityAndShared._1, restoredUnion.activeEntity());
            assertEquals(activeEntityAndShared._2, restoredUnion.get("shared"));
        }
    }

    @Test
    public void redeclared_desc_that_is_invisible_has_a_meta_property_that_is_not_visible_and_is_not_serialised() {
        final EntityType typeInfo = ((TgJackson) jacksonSerialiser).getTypeTable().get(EntityWithInvisibleDesc.class.getName());
        assertNotNull(typeInfo);
        assertFalse(typeInfo.get_props().containsKey("desc"));

        final EntityWithInvisibleDesc entity = factory.getFactory().newEntity(EntityWithInvisibleDesc.class, 1L);
        entity.beginInitialising();
        entity.setKey("Key1");
        entity.setDesc(INVISIBLE_VALUE);
        definersExecutor().execute(entity);

        assertFalse(entity.getProperty("desc").isVisible());
        assertTrue(entity.getProperty("key").isVisible());

        final String json = new String(jacksonSerialiser.serialise(entity), UTF_8);
        assertTrue(json.contains("\"key\":\"Key1\""));
        assertFalse(json.contains(INVISIBLE_VALUE));
        assertFalse(json.contains("\"desc\""));
    }

    @Test
    public void redeclared_desc_that_is_invisible_in_centres_only_has_a_visible_meta_property_and_is_serialised() {
        final EntityType typeInfo = ((TgJackson) jacksonSerialiser).getTypeTable().get(EntityWithDescInvisibleInCentres.class.getName());
        assertNotNull(typeInfo);
        assertTrue(typeInfo.get_props().containsKey("desc"));

        final EntityWithDescInvisibleInCentres entity = factory.getFactory().newEntity(EntityWithDescInvisibleInCentres.class, 1L);
        entity.beginInitialising();
        entity.setKey("Key1");
        entity.setDesc("Desc1");
        definersExecutor().execute(entity);

        assertTrue(entity.getProperty("desc").isVisible());
        assertTrue(new String(jacksonSerialiser.serialise(entity), UTF_8).contains("\"desc\":\"Desc1\""));
    }

    /// Attribute `visible` of meta-properties and serialisation are determined by the same predicate, `AnnotationReflector.isInvisible`.
    /// This test asserts that they agree for every property of entity types with invisible properties, including `key` and `desc`:
    /// an invisible property has a meta-property that is not visible, and a property with such a meta-property is not known to clients.
    ///
    @Test
    public void visibility_of_meta_properties_agrees_with_invisibility_of_properties_and_with_the_properties_known_to_clients() {
        final List<Class<? extends AbstractEntity<?>>> entityTypes = List.of(
                EntityWithMetaProperty.class,
                EntityWithKeyMemberInvisibleInCentres.class,
                EntityWithInvisibleDesc.class,
                EntityWithDescInvisibleInCentres.class,
                EntityWithCompositeKey.class,
                EntityWithSingleMemberCompositeKey.class,
                EntityWithString.class);
        for (final var entityType : entityTypes) {
            final EntityType typeInfo = ((TgJackson) jacksonSerialiser).getTypeTable().get(entityType.getName());
            assertNotNull(typeInfo);
            final AbstractEntity<?> entity = factory.getFactory().newEntity(entityType, 1L);
            final boolean hasCompositeKey = isCompositeEntity(entityType);
            assertFalse(entity.getProperties().isEmpty());
            entity.getProperties().forEach((name, metaProp) -> {
                final String prop = "%s.%s".formatted(entityType.getSimpleName(), name);
                final boolean invisible = AnnotationReflector.isInvisible(Finder.getFieldByName(entityType, name));
                final boolean compositeKey = AbstractEntity.KEY.equals(name) && hasCompositeKey;
                assertEquals("Unexpected visibility of the meta-property for [%s].".formatted(prop), !invisible && !compositeKey, metaProp.isVisible());
                if (!metaProp.isVisible()) {
                    assertFalse("Property [%s] should not be known to clients.".formatted(prop), typeInfo.get_props().containsKey(name));
                }
            });
        }
    }

    @Test
    public void non_default_valueChangeCount_in_meta_property_that_became_default_restores() {
        final AbstractEntity<?> entity = factory.createNonDefaultChangeCountMetaPropThatBecameDefault();
        final String value = "Ok Ok";
        final String originalValue = "Ok";
        checkMetaValues(entity.getProperty("propWithValueChangeCount"), null, null, value, originalValue, originalValue, null, value, true, 0, true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("propWithValueChangeCount"), null, null, value, originalValue, originalValue, null, value, true, 0, true, true, false, true);
    }

    @Test
    public void meta_property_with_id_only_proxies_restores() {
        final AbstractEntity<?> entity = factory.createEntityMetaPropWithIdOnlyProxyValues();
        entity.beginInitialising();
        entity.set("prop", createIdOnlyProxy(10L));
        definersExecutor().execute(entity);

        entity.beginInitialising().set("prop", createIdOnlyProxy(11L)).endInitialising();

        final Object value = createIdOnlyProxy(11L);
        final Object originalValue = createIdOnlyProxy(10L);
        final Object prevValue = createIdOnlyProxy(10L);
        checkMetaValues(entity.getProperty("prop"), null, null, value, originalValue, originalValue, null, value, /* tricked by using initialising state */ false, 0, /* tricked by using initialising state [END] */ true, true, false, true);

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);
        checkMetaValues(restoredEntity.getProperty("prop"), null, null, value, originalValue, prevValue, null, value, true, 0, true, true, false, true);
    }
    /////////////////////////////// MetaProperty restoration [END] ///////////////////////////////
    private AbstractEntity createIdOnlyProxy(final long id) {
        final IIdOnlyProxiedEntityTypeCache idOnlyProxiedEntityTypeCache = ((TgJackson) jacksonSerialiser).idOnlyProxiedEntityTypeCache;
        return EntityFactory.newPlainEntity(idOnlyProxiedEntityTypeCache.getIdOnlyProxiedTypeFor(OtherEntity.class), id);
    }

    private AbstractEntity createIdOnlyProxy() {
        return createIdOnlyProxy(189L);
    }

    @Test
    public void uninstrumented_entity_with_proxy_type_should_be_restored_into_uninstrumented_entity_with_the_same_proxy_type() {
        final Class<EntityWithOtherEntity> entityType = EntityWithOtherEntity.class;
        final AbstractEntity entity = factory.createUninstrumentedEntity(true, entityType);

        final Class expectedProxyType = EntityProxyContainer.proxy(entityType, "prop");

        assertEquals(1, entity.proxiedPropertyNames().size());
        assertTrue(entity.proxiedPropertyNames().contains("prop"));
        assertEquals(expectedProxyType, entity.getClass());

        final AbstractEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), entityType);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals(1, restoredEntity.proxiedPropertyNames().size());
        assertTrue(restoredEntity.proxiedPropertyNames().contains("prop"));
        assertEquals(expectedProxyType, restoredEntity.getClass());
    }

    @Test
    public void uninstrumented_entity_with_id_only_proxy_property_should_be_restored_into_uninstrumented_entity_with_the_same_id_only_proxy_property() {
        final Class<EntityWithOtherEntity> entityType = EntityWithOtherEntity.class;
        final AbstractEntity entity = factory.createUninstrumentedEntity(false, entityType).beginInitialising().set("prop", createIdOnlyProxy()).endInitialising();

        final Class expectedType = entityType;

        assertEquals(0, entity.proxiedPropertyNames().size());
        assertTrue(((AbstractEntity) entity.get("prop")).isIdOnlyProxy());
        assertEquals(expectedType, entity.getClass());

        final AbstractEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), entityType);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals(0, restoredEntity.proxiedPropertyNames().size());
        assertTrue(((AbstractEntity) restoredEntity.get("prop")).isIdOnlyProxy());
        assertEquals(entity.get("prop").getClass(), restoredEntity.get("prop").getClass()); // literally the same id-only proxy type
        assertEquals(expectedType, restoredEntity.getClass());
    }

    @Test
    public void instrumented_entity_with_proxy_type_should_be_restored_into_instrumented_entity_with_the_same_proxy_type() {
        final Class<EntityWithOtherEntity> entityType = EntityWithOtherEntity.class;
        final AbstractEntity entity = factory.createInstrumentedEntity(true, entityType);

        final Class expectedProxyType = EntityProxyContainer.proxy(entityType, "prop");

        assertTrue(entity.getProperty("prop").isProxy());
        assertEquals(1, entity.proxiedPropertyNames().size());
        assertTrue(entity.proxiedPropertyNames().contains("prop"));
        assertEquals(expectedProxyType, entity.getClass().getSuperclass());

        final AbstractEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), entityType);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertTrue(restoredEntity.getProperty("prop").isProxy());
        assertEquals(1, restoredEntity.proxiedPropertyNames().size());
        assertTrue(restoredEntity.proxiedPropertyNames().contains("prop"));
        assertEquals(expectedProxyType, restoredEntity.getClass().getSuperclass());
    }

    @Test
    public void instrumented_entity_with_id_only_proxy_property_should_be_restored_into_instrumented_entity_with_the_same_id_only_proxy_property() {
        final Class<EntityWithOtherEntity> entityType = EntityWithOtherEntity.class;
        final AbstractEntity entity = factory.createInstrumentedEntity(false, entityType).beginInitialising().set("prop", createIdOnlyProxy()).endInitialising();

        final Class expectedType = entityType;

        assertEquals(0, entity.proxiedPropertyNames().size());
        assertTrue(((AbstractEntity) entity.get("prop")).isIdOnlyProxy());
        assertEquals(expectedType, entity.getClass().getSuperclass());

        final AbstractEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), entityType);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals(0, restoredEntity.proxiedPropertyNames().size());
        assertTrue(((AbstractEntity) restoredEntity.get("prop")).isIdOnlyProxy());
        assertEquals(entity.get("prop").getClass(), restoredEntity.get("prop").getClass()); // literally the same id-only proxy type
        assertEquals(expectedType, restoredEntity.getClass().getSuperclass());
    }

    @Test
    public void uninstrumented_generated_entity_with_proxy_type_should_be_restored_into_uninstrumented_generated_entity_with_the_same_proxy_type() {
        final Class<EntityWithOtherEntity> entityType = EntityWithOtherEntity.class;
        final T2<AbstractEntity<?>, Class<AbstractEntity<?>>> entityAndGeneratedType = factory.createUninstrumentedGeneratedEntity(true, entityType);
        final AbstractEntity<?> entity = entityAndGeneratedType._1;
        final Class<AbstractEntity<?>> generatedType = entityAndGeneratedType._2;
        // generated type needs to be registered inside Jackson engine to be able to properly serialise / deserialise such instances
        ((TgJackson) jacksonSerialiser).registerNewEntityType(generatedType);
        ((TgJackson) jacksonDeserialiser).registerNewEntityType(generatedType);

        final Class<? extends AbstractEntity<?>> expectedProxyType = EntityProxyContainer.proxy(generatedType, "prop");

        assertEquals(1, entity.proxiedPropertyNames().size());
        assertTrue(entity.proxiedPropertyNames().contains("prop"));
        assertEquals(expectedProxyType, entity.getClass());

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), generatedType);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals(1, restoredEntity.proxiedPropertyNames().size());
        assertTrue(restoredEntity.proxiedPropertyNames().contains("prop"));
        assertEquals(expectedProxyType, restoredEntity.getClass());
    }

    @Test
    public void uninstrumented_generated_entity_with_id_only_proxy_property_should_be_restored_into_uninstrumented_generated_entity_with_the_same_id_only_proxy_property() {
        final Class<EntityWithOtherEntity> entityType = EntityWithOtherEntity.class;
        final T2<AbstractEntity<?>, Class<AbstractEntity<?>>> entityAndGeneratedType = factory.createUninstrumentedGeneratedEntity(false, entityType);
        final AbstractEntity<?> entity = entityAndGeneratedType._1;
        entity.beginInitialising().set("prop", createIdOnlyProxy()).endInitialising();
        final Class<AbstractEntity<?>> generatedType = entityAndGeneratedType._2;
        // generated type needs to be registered inside Jackson engine to be able to properly serialise / deserialise such instances
        ((TgJackson) jacksonSerialiser).registerNewEntityType(generatedType);
        ((TgJackson) jacksonDeserialiser).registerNewEntityType(generatedType);

        final Class expectedType = generatedType;

        assertEquals(0, entity.proxiedPropertyNames().size());
        assertTrue(((AbstractEntity) entity.get("prop")).isIdOnlyProxy());
        assertEquals(expectedType, entity.getClass());

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), generatedType);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals(0, restoredEntity.proxiedPropertyNames().size());
        assertTrue(((AbstractEntity) restoredEntity.get("prop")).isIdOnlyProxy());
        assertEquals(entity.get("prop").getClass(), restoredEntity.get("prop").getClass()); // literally the same id-only proxy type
        assertEquals(expectedType, restoredEntity.getClass());
    }

    @Test
    public void instrumented_generated_entity_with_proxy_type_should_be_restored_into_instrumented_generated_entity_with_the_same_proxy_type() {
        final Class<EntityWithOtherEntity> entityType = EntityWithOtherEntity.class;
        final T2<AbstractEntity<?>, Class<AbstractEntity<?>>> entityAndGeneratedType = factory.createInstrumentedGeneratedEntity(true, entityType);
        final AbstractEntity<?> entity = entityAndGeneratedType._1;
        final Class<AbstractEntity<?>> generatedType = entityAndGeneratedType._2;
        // generated type needs to be registered inside Jackson engine to be able to properly serialise / deserialise such instances
        ((TgJackson) jacksonSerialiser).registerNewEntityType(generatedType);
        ((TgJackson) jacksonDeserialiser).registerNewEntityType(generatedType);

        final Class<? extends AbstractEntity<?>> expectedProxyType = EntityProxyContainer.proxy(generatedType, "prop");

        assertTrue(entity.getProperty("prop").isProxy());
        assertEquals(1, entity.proxiedPropertyNames().size());
        assertTrue(entity.proxiedPropertyNames().contains("prop"));
        assertEquals(expectedProxyType, entity.getClass().getSuperclass());

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), generatedType);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertTrue(restoredEntity.getProperty("prop").isProxy());
        assertEquals(1, restoredEntity.proxiedPropertyNames().size());
        assertTrue(restoredEntity.proxiedPropertyNames().contains("prop"));
        assertEquals(expectedProxyType, restoredEntity.getClass().getSuperclass());
    }

    @Test
    public void instrumented_generated_entity_with_id_only_proxy_property_should_be_restored_into_instrumented_generated_entity_with_the_same_id_only_proxy_property() {
        final Class<EntityWithOtherEntity> entityType = EntityWithOtherEntity.class;
        final T2<AbstractEntity<?>, Class<AbstractEntity<?>>> entityAndGeneratedType = factory.createInstrumentedGeneratedEntity(false, entityType);
        final AbstractEntity<?> entity = entityAndGeneratedType._1;
        entity.beginInitialising().set("prop", createIdOnlyProxy()).endInitialising();
        final Class<AbstractEntity<?>> generatedType = entityAndGeneratedType._2;
        // generated type needs to be registered inside Jackson engine to be able to properly serialise / deserialise such instances
        ((TgJackson) jacksonSerialiser).registerNewEntityType(generatedType);
        ((TgJackson) jacksonDeserialiser).registerNewEntityType(generatedType);

        final Class expectedType = generatedType;

        assertEquals(0, entity.proxiedPropertyNames().size());
        assertTrue(((AbstractEntity) entity.get("prop")).isIdOnlyProxy());
        assertEquals(expectedType, entity.getClass().getSuperclass());

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), generatedType);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals(0, restoredEntity.proxiedPropertyNames().size());
        assertTrue(((AbstractEntity) restoredEntity.get("prop")).isIdOnlyProxy());
        assertEquals(entity.get("prop").getClass(), restoredEntity.get("prop").getClass()); // literally the same id-only proxy type
        assertEquals(expectedType, restoredEntity.getClass().getSuperclass());
    }

    @Test
    public void entity_with_prop_with_failure_should_be_restored() {
        final EntityWithString entity = factory.createEntityWithStringAndFailure();
        assertNull("Entity's first warning is empty.", entity.getProperty("prop").getFirstWarning());
        final Result firstFailure = entity.getProperty("prop").getFirstFailure();
        assertNotNull("Entity's first failure is not empty.", firstFailure);
        assertEquals("Entity's first failure type is Result.", firstFailure.getClass(), Result.class);
        assertEquals("Entity's first failure message is 'Exception.'.", firstFailure.getMessage(), "Exception.");
        assertTrue("Entity's first failure instance equals to holding entity by reference.", firstFailure.getInstance() == entity);

        final EntityWithString restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithString.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "okay", restoredEntity.getProp());
        assertNull("Restored entity's first warning is empty.", restoredEntity.getProperty("prop").getFirstWarning());
        final Result restoredFirstFailure = restoredEntity.getProperty("prop").getFirstFailure();
        assertNotNull("Restored entity's first failure is not empty.", restoredFirstFailure);
        assertEquals("Restored entity's first failure type is Result.", restoredFirstFailure.getClass(), Result.class);
        assertEquals("Restored entity's first failure message is 'Exception.'.", restoredFirstFailure.getMessage(), "Exception.");
        assertTrue("Restored entity's first failure instance equals to holding restored entity by reference.", restoredFirstFailure.getInstance() == restoredEntity);
    }

    @Test
    public void entity_with_prop_with_propertyConflict_should_be_restored() {
        final EntityWithString entity = factory.createEntityWithStringAndPropertyConflict();
        assertNull("Entity's first warning is empty.", entity.getProperty("prop").getFirstWarning());
        final Result firstFailure = entity.getProperty("prop").getFirstFailure();
        assertNotNull("Entity's first failure is not empty.", firstFailure);
        assertEquals("Entity's first failure type is PropertyConflict.", firstFailure.getClass(), PropertyConflict.class);
        assertEquals("Entity's first failure message is 'Exception.'.", firstFailure.getMessage(), "Exception.");
        assertTrue("Entity's first failure instance equals to holding entity by reference.", firstFailure.getInstance() == entity);

        final EntityWithString restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithString.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "okay", restoredEntity.getProp());
        assertNull("Restored entity's first warning is empty.", restoredEntity.getProperty("prop").getFirstWarning());
        final Result restoredFirstFailure = restoredEntity.getProperty("prop").getFirstFailure();
        assertNotNull("Restored entity's first failure is not empty.", restoredFirstFailure);
        assertEquals("Restored entity's first failure type is PropertyConflict.", restoredFirstFailure.getClass(), PropertyConflict.class);
        assertEquals("Restored entity's first failure message is 'Exception.'.", restoredFirstFailure.getMessage(), "Exception.");
        assertTrue("Restored entity's first failure instance equals to holding restored entity by reference.", restoredFirstFailure.getInstance() == restoredEntity);
    }

    @Test
    public void entity_with_prop_with_warning_should_be_restored() {
        final EntityWithString entity = factory.createEntityWithStringAndWarning();
        assertNull("Entity's first failure is empty.", entity.getProperty("prop").getFirstFailure());
        final Result firstWarning = entity.getProperty("prop").getFirstWarning();
        assertNotNull("Entity's first warning is not empty.", firstWarning);
        assertEquals("Entity's first warning type is Warning.", firstWarning.getClass(), Warning.class);
        assertEquals("Entity's first warning message is 'Warning.'.", firstWarning.getMessage(), "Warning.");
        assertTrue("Entity's first warning instance equals to holding entity by reference.", firstWarning.getInstance() == entity);

        final EntityWithString restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithString.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "okay", restoredEntity.getProp());
        assertNull("Restored entity's first failure is empty.", restoredEntity.getProperty("prop").getFirstFailure());
        final Result restoredFirstWarning = restoredEntity.getProperty("prop").getFirstWarning();
        assertNotNull("Restored entity's first warning is not empty.", restoredFirstWarning);
        assertEquals("Restored entity's first warning type is Warning.", restoredFirstWarning.getClass(), Warning.class);
        assertEquals("Restored entity's first warning message is 'Warning.'.", restoredFirstWarning.getMessage(), "Warning.");
        assertTrue("Restored entity's first warning instance equals to holding restored entity by reference.", restoredFirstWarning.getInstance() == restoredEntity);
    }

    @Test
    public void entity_with_prop_with_successful_result_should_be_restored() {
        final EntityWithString entity = factory.createEntityWithStringAndSuccessfulResult();
        assertNull("Entity's first failure is empty.", entity.getProperty("prop").getFirstFailure());
        assertNull("Entity's first warning is empty.", entity.getProperty("prop").getFirstWarning());

        final EntityWithString restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithString.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "okay", restoredEntity.getProp());
        assertNull("Restored entity's first failure is empty.", restoredEntity.getProperty("prop").getFirstFailure());
        assertNull("Restored entity's first warning is empty.", restoredEntity.getProperty("prop").getFirstWarning());
    }

    @Test
    public void entity_with_definer_should_be_restored_and_its_definer_should_not_be_invoked_afterwards() {
        final EntityWithDefiner entity = factory.createEntityWithPropertyWithDefiner();
        assertNull("Entity should have uninitialised prop2.", entity.getProp2());
        final EntityWithDefiner restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithDefiner.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", "okay", restoredEntity.getProp());
        assertNull("Restored entity should have uninitialised prop2 even if definer exists that is triggered on prop to change prop2.", restoredEntity.getProp2());
    }

    @Test
    public void entity_with_boolean_prop_should_be_restored() {
        final EntityWithBoolean entity = factory.createEntityWithBoolean();
        final EntityWithBoolean restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithBoolean.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", true, restoredEntity.isProp());
        assertFalse("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_date_prop_should_be_restored() {
        final EntityWithDate entity = factory.createEntityWithDate();

        final EntityWithDate restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithDate.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", testingDate, restoredEntity.getProp());
        assertFalse("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_money_prop_should_be_restored() {
        final EntityWithMoney entity = factory.createEntityWithMoney();
        final EntityWithMoney restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithMoney.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", new Money("54.00", 20, Currency.getInstance("AUD")), restoredEntity.getProp());
        assertFalse("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_other_entity_prop_should_be_restored() {
        final EntityWithOtherEntity entity = factory.createEntityWithOtherEntity();
        final EntityWithOtherEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithOtherEntity.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", factory.getFactory().newEntity(OtherEntity.class, 1L, "other_key", "description"), restoredEntity.getProp());
        assertFalse("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_the_same_entity_prop_should_be_restored() {
        final EntityWithSameEntity entity = factory.createEntityWithSameEntity();
        final EntityWithSameEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithSameEntity.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", factory.getFactory().newEntity(EntityWithSameEntity.class, 2L, "key2", "description"), restoredEntity.getProp());
        assertFalse("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_the_same_entity_prop_and_circular_referencing_itself_should_be_restored() {
        final EntityWithSameEntity entity = factory.createEntityWithSameEntityCircularlyReferencingItself();
        final EntityWithSameEntity restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithSameEntity.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", restoredEntity, restoredEntity.getProp());
        assertFalse("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_the_other_entity_prop_and_double_circular_reference_should_be_restored() {
        final Entity1WithEntity2 entity1 = factory.createEntityWithOtherEntityCircularlyReferencingItself();
        final Entity1WithEntity2 restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity1), Entity1WithEntity2.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity1 == restoredEntity);
        assertEquals("Incorrect prop.", entity1.getProp(), restoredEntity.getProp());
        assertFalse("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_the_set_of_entities_prop_and_circular_referencing_itself_should_be_restored() {
        final EntityWithSetOfEntities entity = factory.createEntityWithSetOfSameEntities();
        assertFalse("Incorrect prop dirtiness.", entity.getProperty("prop").isDirty());
        assertFalse("Incorrect prop changedFromOriginal.", entity.getProperty("prop").isChangedFromOriginal());

        final EntityWithSetOfEntities restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithSetOfEntities.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        final Set<EntityWithSetOfEntities> resPropVal = new HashSet<>();
        resPropVal.add(factory.getFactory().newEntity(EntityWithSetOfEntities.class, 2L, "key2", "description"));
        resPropVal.add(restoredEntity);

        assertFalse("Restored prop should not be the same reference.", entity.getProp() == restoredEntity.getProp());
        assertEquals("Restored collection prop should have the same size.", entity.getProp().size(), restoredEntity.getProp().size());
        final Iterator<EntityWithSetOfEntities> propIter = entity.getProp().iterator();
        final Iterator<EntityWithSetOfEntities> restoredPropIter = restoredEntity.getProp().iterator();
        while (propIter.hasNext()) {
            final EntityWithSetOfEntities propEntity = propIter.next();
            final EntityWithSetOfEntities restoredPropEntity = restoredPropIter.next();
            assertEquals("Incorrect collection element.", propEntity, restoredPropEntity);
            assertFalse("Incorrect collection element.", propEntity == restoredPropEntity);
        }

        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
        assertFalse("Incorrect prop changedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
    }

    @Test
    public void entity_with_the_list_of_entities_prop_and_circular_referencing_itself_should_be_restored() {
        final EntityWithListOfEntities entity = factory.createEntityWithListOfSameEntities();
        assertFalse("Incorrect prop dirtiness.", entity.getProperty("prop").isDirty());
        assertFalse("Incorrect prop changedFromOriginal.", entity.getProperty("prop").isChangedFromOriginal());

        final EntityWithListOfEntities restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithListOfEntities.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        final List<EntityWithListOfEntities> resPropVal = new ArrayList<>();
        resPropVal.add(factory.getFactory().newEntity(EntityWithListOfEntities.class, 2L, "key2", "description"));
        resPropVal.add(restoredEntity);

        assertFalse("Restored prop should not be the same reference.", entity.getProp() == restoredEntity.getProp());
        assertEquals("Restored collection prop should have the same size.", entity.getProp().size(), restoredEntity.getProp().size());
        final Iterator<EntityWithListOfEntities> propIter = entity.getProp().iterator();
        final Iterator<EntityWithListOfEntities> restoredPropIter = restoredEntity.getProp().iterator();
        while (propIter.hasNext()) {
            final EntityWithListOfEntities propEntity = propIter.next();
            final EntityWithListOfEntities restoredPropEntity = restoredPropIter.next();
            assertEquals("Incorrect collection element.", propEntity, restoredPropEntity);
            assertFalse("Incorrect collection element.", propEntity == restoredPropEntity);
        }

        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
        assertFalse("Incorrect prop changedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
    }

    @Test
    public void entity_with_the_ARRAYS_ASLIST_of_entities_prop_and_circular_referencing_itself_should_be_restored() {
        final EntityWithListOfEntities entity = factory.createEntityWithArraysAsListOfSameEntities();
        assertFalse("Incorrect prop dirtiness.", entity.getProperty("prop").isDirty());
        assertFalse("Incorrect prop changedFromOriginal.", entity.getProperty("prop").isChangedFromOriginal());

        final EntityWithListOfEntities restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithListOfEntities.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        final List<EntityWithListOfEntities> resPropVal = new ArrayList<>();
        resPropVal.add(factory.getFactory().newEntity(EntityWithListOfEntities.class, 2L, "key2", "description"));
        resPropVal.add(restoredEntity);

        assertFalse("Restored prop should not be the same reference.", entity.getProp() == restoredEntity.getProp());
        assertEquals("Restored collection prop should have the same size.", entity.getProp().size(), restoredEntity.getProp().size());
        final Iterator<EntityWithListOfEntities> propIter = entity.getProp().iterator();
        final Iterator<EntityWithListOfEntities> restoredPropIter = restoredEntity.getProp().iterator();
        while (propIter.hasNext()) {
            final EntityWithListOfEntities propEntity = propIter.next();
            final EntityWithListOfEntities restoredPropEntity = restoredPropIter.next();
            assertEquals("Incorrect collection element.", propEntity, restoredPropEntity);
            assertFalse("Incorrect collection element.", propEntity == restoredPropEntity);
        }

        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
        assertFalse("Incorrect prop changedFromOriginal.", restoredEntity.getProperty("prop").isChangedFromOriginal());
    }

    @Test
    public void entity_with_the_map_of_entities_prop_and_circular_referencing_itself_should_be_restored() {
        final EntityWithMapOfEntities entity = factory.createEntityWithMapOfSameEntities();
        assertFalse("Incorrect prop dirtiness.", entity.getProperty("prop").isDirty());

        final EntityWithMapOfEntities restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithMapOfEntities.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        final Map<EntityWithMapOfEntities, EntityWithMapOfEntities> resPropVal = new LinkedHashMap<>();
        resPropVal.put(factory.getFactory().newEntity(EntityWithMapOfEntities.class, 2L, "key2", "description"), factory.getFactory().newEntity(EntityWithMapOfEntities.class, 2L, "key3", "description"));
        resPropVal.put(restoredEntity, restoredEntity);

        assertFalse("Restored prop should not be the same reference.", entity.getProp() == restoredEntity.getProp());
        assertEquals("Restored collection prop should have the same size.", entity.getProp().size(), restoredEntity.getProp().size());
        final Iterator<Map.Entry<String, EntityWithMapOfEntities>> propIter = entity.getProp().entrySet().iterator();
        final Iterator<Map.Entry<String, EntityWithMapOfEntities>> restoredPropIter = restoredEntity.getProp().entrySet().iterator();
        while (propIter.hasNext()) {
            final Map.Entry<String, EntityWithMapOfEntities> propEntry = propIter.next();
            final Map.Entry<String, EntityWithMapOfEntities> restoredPropEntry = restoredPropIter.next();
            assertEquals("Incorrect key element.", propEntry.getKey(), restoredPropEntry.getKey());
            assertEquals("Incorrect value element.", propEntry.getValue(), restoredPropEntry.getValue());
            // assertFalse("Incorrect key element.", propEntry.getKey() == restoredPropEntry.getKey()); the reference is the same for equal strings?
            assertFalse("Incorrect value element.", propEntry.getValue() == restoredPropEntry.getValue());
        }

        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("prop").isDirty());
    }

    @Test
    public void entity_with_composite_key_should_be_restored() {
        final EntityWithCompositeKey entity = factory.createEntityWithCompositeKey();
        final EntityWithCompositeKey restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithCompositeKey.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);
        assertEquals("Incorrect prop.", factory.getFactory().newEntity(EmptyEntity.class, 1L, "key", "desc"), restoredEntity.getKey1());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("key1").isDirty());
        assertFalse("Incorrect prop changedFromOriginal.", restoredEntity.getProperty("key1").isChangedFromOriginal());
        assertEquals("Incorrect prop.", BigDecimal.TEN, restoredEntity.getKey2());
        assertFalse("Incorrect prop dirtiness.", restoredEntity.getProperty("key2").isDirty());
        assertFalse("Incorrect prop changedFromOriginal.", restoredEntity.getProperty("key2").isChangedFromOriginal());
    }

    @Test
    public void successful_result_with_entity_should_be_restored() {
        final EntityWithInteger entity = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key", null);
        entity.setProp(Integer.valueOf(23));
        final Result result = successful(entity);
        final Result restoredResult = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(result), Result.class);

        assertNotNull("Restored result could not be null.", restoredResult);
        assertTrue("Restored result should be successful.", restoredResult.isSuccessful());
        assertTrue("Restored result should be successful without warning.", restoredResult.isSuccessfulWithoutWarning());
        assertNull("Restored result should not have exception.", restoredResult.getEx());
        assertNotNull("Restored result should have message.", restoredResult.getMessage());
        assertNotNull("Restored result should have instance.", restoredResult.getInstance());

        assertFalse("Property should not be dirty.", ((EntityWithInteger) restoredResult.getInstance()).getProperty("desc").isDirty()); // has default value
        assertTrue("Property should be dirty.", ((EntityWithInteger) restoredResult.getInstance()).getProperty("prop").isDirty());
        assertTrue("Entity should stay dirty after marshaling.", ((EntityWithInteger) restoredResult.getInstance()).isDirty());
    }

    @Test
    public void unsuccessful_result_with_entity_and_exception_should_be_restored() {
        final EntityWithInteger entity = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key", null);
        entity.setProp(Integer.valueOf(23));
        final Result result = failure(entity, "exception message");
        final Result restoredResult = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(result), Result.class);

        assertNotNull("Restored result could not be null", restoredResult);
        assertNotNull("Restored result should have exception", restoredResult.getEx());
        assertNotNull("Restored result should have message", restoredResult.getMessage());
        assertNotNull("Restored result should have instance", restoredResult.getInstance());
    }

    @Test
    public void successful_warning_with_entity_should_be_restored() {
        final EntityWithInteger entity = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key", null);
        entity.setProp(Integer.valueOf(23));
        final Warning warning = warning(entity, "warning message");
        final Result restoredWarning = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(warning), Result.class);

        assertNotNull("Restored warning could not be null", restoredWarning);
        assertTrue("Restored warning could not be null", restoredWarning.isWarning());
        assertFalse("Restored warning could not be null", restoredWarning.isSuccessfulWithoutWarning());
        assertNotNull("Restored warning should have message", restoredWarning.getMessage());
        assertNotNull("Restored warning should have instance", restoredWarning.getInstance());

        assertFalse("Property should not be dirty.", ((EntityWithInteger) restoredWarning.getInstance()).getProperty("desc").isDirty());
        assertTrue("Property should be dirty.", ((EntityWithInteger) restoredWarning.getInstance()).getProperty("prop").isDirty());
        assertTrue("Entity should stay dirty after marshaling.", ((EntityWithInteger) restoredWarning.getInstance()).isDirty());
    }

    @Test
    public void successful_informative_with_entity_should_be_restored() {
        final EntityWithInteger entity = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key", null);
        entity.setProp(Integer.valueOf(23));
        final Informative informative = informative(entity, "information message");
        final Result restoredInformative = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(informative), Result.class);

        assertNotNull("Restored informative could not be null", restoredInformative);
        assertTrue("Restored information should be of Informative type", restoredInformative.isInformative());
        assertFalse("Restored information could not be null", restoredInformative.isSuccessfulWithoutWarningAndInformative());
        assertNotNull("Restored information should have message", restoredInformative.getMessage());
        assertNotNull("Restored information should have instance", restoredInformative.getInstance());

        assertFalse("Property should not be dirty.", ((EntityWithInteger) restoredInformative.getInstance()).getProperty("desc").isDirty());
        assertTrue("Property should be dirty.", ((EntityWithInteger) restoredInformative.getInstance()).getProperty("prop").isDirty());
        assertTrue("Entity should stay dirty after marshaling.", ((EntityWithInteger) restoredInformative.getInstance()).isDirty());
    }

    @Test
    @Ignore
    public void entity_with_property_descriptor_prop_should_be_restored() {
    }

    @Test
    @Ignore
    public void entity_with_byte_array_prop_should_be_restored() {
    }

    @Test
    public void test_serialisation_of_entity_with_polymorphyc_property() {
        final EntityWithPolymorphicProp entity = factory.getFactory().newEntity(EntityWithPolymorphicProp.class, 1L, "key", "description");
        entity.setPolyProperty(factory.getFactory().newEntity(SubBaseEntity1.class, 1L, "key", "description"));

        jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithPolymorphicProp.class);
    }

    @Test
    public void test_serialisation_of_entity_with_polymorphyc_property_defined_as_AbstractEntity() {
        final EntityWithPolymorphicAEProp entity = factory.getFactory().newEntity(EntityWithPolymorphicAEProp.class, 1L, "key", "description");
        entity.setPolyProperty(factory.getFactory().newEntity(SubBaseEntity1.class, 1L, "key", "description"));

        jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), EntityWithPolymorphicAEProp.class);
    }

    @Test
    public void test_deserialisation_when_specifying_ancestor_as_the_type() {
        final EntityWithInteger entity = factory.getFactory().newEntity(EntityWithInteger.class, 1L, "key", "description");

        final AbstractEntity<?> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), AbstractEntity.class);

        assertNotNull("Restored entity could not be null", restoredEntity);
        assertEquals("Incorrectly restored key.", "key", restoredEntity.getKey());
        assertEquals("Incorrectly restored description.", "description", restoredEntity.getDesc());
        assertEquals("Incorrectly restored entity type.", EntityWithInteger.class, restoredEntity.getType());
    }

    @Test
    public void property_descriptor_should_be_restored() {
        final PropertyDescriptor<EntityWithInteger> entity = factory.createPropertyDescriptor();

        final PropertyDescriptor<EntityWithInteger> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), PropertyDescriptor.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals("Incorrect key.", "EntityWithInteger prop Title", restoredEntity.getKey());
        assertEquals("Incorrect desc.", "EntityWithInteger prop Desc", restoredEntity.getDesc());
        assertEquals("Incorrect entityType.", EntityWithInteger.class, restoredEntity.getEntityType());
        assertEquals("Incorrect propertyName.", "prop", restoredEntity.getPropertyName());
    }

    @Test
    public void instrumented_property_descriptor_should_be_restored() {
        final PropertyDescriptor<EntityWithInteger> entity = factory.createPropertyDescriptorInstrumented();

        final PropertyDescriptor<EntityWithInteger> restoredEntity = jacksonDeserialiser.deserialise(jacksonSerialiser.serialise(entity), PropertyDescriptor.class);

        assertNotNull("Entity has not been deserialised successfully.", restoredEntity);
        assertFalse("Restored entity should not be the same entity.", entity == restoredEntity);

        assertEquals("Incorrect key.", "EntityWithInteger prop Title", restoredEntity.getKey());
        assertTrue("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("key").isChangedFromOriginal()); // 'new' entity -- that is why it should be changed from original
        assertTrue("Incorrect prop dirtiness.", restoredEntity.getProperty("key").isDirty()); // 'new' entity -- that is why it should be dirty

        assertEquals("Incorrect desc.", "EntityWithInteger prop Desc", restoredEntity.getDesc());
        assertTrue("Incorrect prop ChangedFromOriginal.", restoredEntity.getProperty("desc").isChangedFromOriginal()); // 'new' entity -- that is why it should be changed from original
        assertTrue("Incorrect prop dirtiness.", restoredEntity.getProperty("desc").isDirty()); // 'new' entity -- that is why it should be dirty

        assertEquals("Incorrect entityType.", EntityWithInteger.class, restoredEntity.getEntityType());
        assertEquals("Incorrect propertyName.", "prop", restoredEntity.getPropertyName());
    }

}
