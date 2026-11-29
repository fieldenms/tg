package ua.com.fielden.platform.entity.meta;

import com.google.inject.Injector;
import org.junit.Test;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.exceptions.EntityException;
import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.test.CommonEntityTestIocModuleWithPropertyFactory;
import ua.com.fielden.platform.test_entities.Entity;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.entity.AbstractEntity.DESC;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;

/// Ensures correct instantiation of [PropertyDescriptor].
///
public class PropertyDescriptorTest {

    private final Injector injector = new ApplicationInjectorFactory().add(new CommonEntityTestIocModuleWithPropertyFactory()).getInjector();
    private final EntityFactory factory = injector.getInstance(EntityFactory.class);

    @Test
    public void can_represented_ordinary_property() {
        final PropertyDescriptor<Entity> pd = PropertyDescriptor.pd(factory, Entity.class, "firstProperty");
        assertEquals("Incorrect property name.", "firstProperty", pd.getPropertyName());
        assertEquals("Incorrect entity type.", Entity.class, pd.getEntityType());
        assertEquals("Incorrect property title.", "First Property", pd.getKey());
        assertEquals("Incorrect property title.", "First Property", pd.get(KEY));
        assertEquals("Incorrect property desc.", "used for testing", pd.getDesc());
        assertEquals("Incorrect property desc.", "used for testing", pd.get(DESC));
    }

    @Test
    public void can_represent_property_key() {
        final PropertyDescriptor<Entity> pd = PropertyDescriptor.pd(factory, Entity.class, KEY);
        assertEquals("Incorrect property name.", KEY, pd.getPropertyName());
        assertEquals("Incorrect entity type.", Entity.class, pd.getEntityType());
        assertEquals("Incorrect property title.", "Entity No", pd.getKey());
        assertEquals("Incorrect property title.", "Entity No", pd.get(KEY));
        assertEquals("Incorrect property desc.", "Key Property", pd.getDesc());
        assertEquals("Incorrect property desc.", "Key Property", pd.get(DESC));
    }

    @Test
    public void can_represent_property_desc() {
        final PropertyDescriptor<Entity> pd = PropertyDescriptor.pd(factory, Entity.class, AbstractEntity.DESC);
        assertEquals("Incorrect property name.", AbstractEntity.DESC, pd.getPropertyName());
        assertEquals("Incorrect entity type.", Entity.class, pd.getEntityType());
        assertEquals("Incorrect property title.", "Description", pd.getKey());
        assertEquals("Incorrect property title.", "Description", pd.get(KEY));
        assertEquals("Incorrect property desc.", "Description Property", pd.getDesc());
        assertEquals("Incorrect property desc.", "Description Property", pd.get(DESC));
    }

    @Test
    public void supports_invarian_string_representation() {
        final PropertyDescriptor<Entity> pd = PropertyDescriptor.pd(factory, Entity.class, "firstProperty");
        final String expected = "ua.com.fielden.platform.test_entities.Entity:firstProperty";
        assertEquals("Incorrect to string conversion.", expected, pd.toString());
        final PropertyDescriptor<Entity> pdRestored = PropertyDescriptor.fromString(expected, factory, false);
        assertEquals(pd, pdRestored);
    }

    @Test
    public void fromString_with_instrumentation_creates_instrumented_property_descriptor_with_the_given_factory() {
        final PropertyDescriptor<Entity> pd = PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", factory, true);
        assertTrue(pd.isInstrumented());
        assertEquals("firstProperty", pd.getPropertyName());
        assertEquals(Entity.class, pd.getEntityType());
        assertEquals("First Property", pd.getKey());
        assertEquals("First Property", pd.get(KEY));
        assertEquals("used for testing", pd.getDesc());
        assertEquals("used for testing", pd.get(DESC));
    }

    @Test
    public void fromString_without_instrumentation_creates_uninstrumented_property_descriptor_with_the_given_factory() {
        final PropertyDescriptor<Entity> pd = PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", factory, false);
        assertFalse(pd.isInstrumented());
        assertEquals("firstProperty", pd.getPropertyName());
        assertEquals(Entity.class, pd.getEntityType());
        assertEquals("First Property", pd.getKey());
        assertEquals("First Property", pd.get(KEY));
        assertEquals("used for testing", pd.getDesc());
        assertEquals("used for testing", pd.get(DESC));
    }

    @Test
    public void fromString_requires_a_factory() {
        assertThrows(InvalidArgumentException.class, () -> PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", null, false));
    }

    @Test
    public void fromString_requires_a_string_representation() {
        assertThrows(InvalidArgumentException.class, () -> PropertyDescriptor.fromString(null, factory, false));
    }

    @Test(expected=EntityException.class)
    public void reconstruction_from_string_fails_if_type_does_not_exist() throws Exception {
        PropertyDescriptor.fromString("ua.com.fielden.platform.entity.EntityDoesNotExist:firstProperty", factory, false);
    }

    @Test(expected=EntityException.class)
    public void reconstruction_from_string_fails_if_property_does_not_exist() throws Exception {
        PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstPropertyDoesNotExist", factory, false);
    }

    @Test
    public void inequality_holds() {
        final String one = "ua.com.fielden.platform.test_entities.Entity:firstProperty";
        final String two = "ua.com.fielden.platform.test_entities.Entity:observableProperty";
        assertNotEquals(PropertyDescriptor.fromString(one, factory, false), PropertyDescriptor.fromString(two, factory, false));
    }

    @Test
    public void reflexivity_holds_for_equality() {
        final PropertyDescriptor<?> pd = PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", factory, false);
        assertEquals(pd, pd);
    }

    @Test
    public void symmetry_holds_for_equality() {
        final PropertyDescriptor<?> pd1 = PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", factory, false);
        final PropertyDescriptor<?> pd2 = PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", factory, false);
        assertEquals(pd1, pd2);
        assertEquals(pd2, pd1);
        assertEquals(pd1.hashCode(), pd2.hashCode());
    }

    @Test
    public void transitivity_holds_for_equality() {
        final PropertyDescriptor<?> pd1 = PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", factory, false);
        final PropertyDescriptor<?> pd2 = PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", factory, false);
        final PropertyDescriptor<?> pd3 = PropertyDescriptor.fromString("ua.com.fielden.platform.test_entities.Entity:firstProperty", factory, false);
        assertEquals(pd1, pd2);
        assertEquals(pd2, pd3);
        assertEquals(pd1, pd3);
        assertEquals(pd1.hashCode(), pd2.hashCode());
        assertEquals(pd2.hashCode(), pd3.hashCode());
        assertEquals(pd1.hashCode(), pd3.hashCode());
    }

    @Test
    public void PropertyDescriptor_key_has_all_default_String_validations_skipped() {
        final PropertyDescriptor<?> pd = factory.newEntity(PropertyDescriptor.class);
        pd.setKey("  hello,  world  \n");
        assertTrue(pd.getProperty(KEY).isValid());
        assertEquals("  hello,  world  \n", pd.getKey());
    }

}