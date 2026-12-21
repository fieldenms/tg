package ua.com.fielden.platform.reflection.asm.impl;

import net.bytebuddy.ByteBuddy;
import org.junit.Test;
import ua.com.fielden.platform.test_entities.Entity;

import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class DynamicEntityClassLoaderTest {

    @Test
    public void a_type_is_defined_by_the_class_loader_even_if_its_parent_class_loader_has_a_class_with_the_same_name() throws Exception {
        final var classLoader = new DynamicEntityClassLoader(Entity.class.getClassLoader());
        final var name = Entity.class.getName();
        final Class<?> type = classLoader.defineClass(name, new ByteBuddy().subclass(Object.class).name(name).make().getBytes());
        assertSame(classLoader, type.getClassLoader());
    }

    @Test
    public void defining_a_type_that_the_class_loader_has_already_defined_yields_the_existing_type() throws Exception {
        final var classLoader = new DynamicEntityClassLoader(Entity.class.getClassLoader());
        final var name = Entity.class.getName() + "_defined_twice";
        final byte[] bytes = new ByteBuddy().subclass(Object.class).name(name).make().getBytes();
        assertSame(classLoader.defineClass(name, bytes), classLoader.defineClass(name, bytes));
    }

    @Test
    public void findDefinedClass_finds_classes_defined_by_the_class_loader_but_not_classes_it_loaded_by_delegation() throws Exception {
        final var classLoader = new DynamicEntityClassLoader(Entity.class.getClassLoader());
        final var name = Entity.class.getName() + "_subtype";
        // The JVM resolves the supertype of a type through the class loader that defines the type.
        final Class<?> subtype = classLoader.defineClass(name, new ByteBuddy().subclass(Entity.class).name(name).make().getBytes());
        assertSame(Entity.class, subtype.getSuperclass());

        assertEquals(Optional.of(subtype), classLoader.findDefinedClass(name));
        assertEquals(Optional.empty(), classLoader.findDefinedClass(Entity.class.getName()));
    }

}
