package ua.com.fielden.platform.domaintree.impl;

import net.bytebuddy.dynamic.loading.InjectionClassLoader;
import org.junit.Test;
import ua.com.fielden.platform.domaintree.testing.EnhancingMasterEntity;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.reflection.ClassesRetriever;
import ua.com.fielden.platform.reflection.asm.impl.DynamicEntityClassLoader;
import ua.com.fielden.platform.test.CommonEntityTestIocModuleWithPropertyFactory;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.domaintree.ICalculatedProperty.CalculatedPropertyAttribute.NO_ATTR;
import static ua.com.fielden.platform.entity.annotation.IsProperty.DEFAULT_PRECISION;
import static ua.com.fielden.platform.entity.annotation.IsProperty.DEFAULT_SCALE;
import static ua.com.fielden.platform.reflection.asm.impl.DynamicTypeUtils.newInjectionClassLoader;

/// Tests for types that [DomainTreeEnhancer] generates with a given class loader.
///
public class DomainTreeEnhancerClassLoaderTest {

    private static final EntityFactory entityFactory = new ApplicationInjectorFactory()
            .add(new CommonEntityTestIocModuleWithPropertyFactory())
            .getInjector()
            .getInstance(EntityFactory.class);

    @Test
    public void type_is_defined_by_the_given_class_loader_even_if_DynamicEntityClassLoader_has_defined_a_type_with_the_same_name() {
        final var type1 = generateTypeWithCalculatedProperty(Optional.empty(), "5 * integerProp", "Quintuple");
        assertThat(type1.getClassLoader()).isInstanceOf(DynamicEntityClassLoader.class);

        final var classLoader = newClassLoader();
        final var type2 = generateTypeWithCalculatedProperty(Optional.of(classLoader), "5 * integerProp", "Quintuple");
        assertThat(type2.getName()).isEqualTo(type1.getName());
        assertThat(type2.getClassLoader()).isSameAs(classLoader);
        assertThat(type2.getClassLoader()).isNotSameAs(type1.getClassLoader());
    }

    @Test
    public void type_defined_by_a_given_class_loader_cannot_be_found_by_name() {
        final var type = generateTypeWithCalculatedProperty(Optional.of(newClassLoader()), "6 * integerProp", "Sextuple");
        assertThat(ClassesRetriever.maybeFindClass(type.getName())).isEmpty();
    }

    private static Class<?> generateTypeWithCalculatedProperty(final Optional<InjectionClassLoader> classLoader, final String expression, final String title) {
        final var enhancer = new DomainTreeEnhancer(entityFactory, Set.of(EnhancingMasterEntity.class));
        enhancer.addCalculatedProperty(EnhancingMasterEntity.class, "", expression, title, "Desc", NO_ATTR, "integerProp", DEFAULT_PRECISION, DEFAULT_SCALE);
        enhancer.apply(classLoader);
        return enhancer.getManagedType(EnhancingMasterEntity.class);
    }

    private static InjectionClassLoader newClassLoader() {
        return newInjectionClassLoader(EnhancingMasterEntity.class.getClassLoader());
    }

}
