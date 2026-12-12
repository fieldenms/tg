package ua.com.fielden.platform.reflection.asm.impl;

import jakarta.annotation.Nullable;
import net.bytebuddy.dynamic.loading.ByteArrayClassLoader;
import net.bytebuddy.dynamic.loading.InjectionClassLoader;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.Generated;
import ua.com.fielden.platform.reflection.PropertyTypeDeterminator;
import ua.com.fielden.platform.reflection.asm.exceptions.DynamicEntityClassLoaderException;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.stripIfNeeded;
import static ua.com.fielden.platform.reflection.asm.impl.TypeMaker.GET_ORIG_TYPE_METHOD_NAME;

/**
 * A utility class providing various methods for working with dynamically generated types. 
 * 
 * @author TG Team
 */
public class DynamicTypeUtils {

    /**
     * Determines whether a field is a generated one, i.e., a dynamically added/modified field.
     * 
     * @param field
     * @return
     */
    public static boolean isGenerated(final Field field) {
        return field.isAnnotationPresent(Generated.class);
    }

    /**
     * Returns a new list of properties ordered ascendingly according to the following rules:
     * <ul>
     *  <li>A generated property is greater than a non-generated one.</li>
     *  <li>Non-generated properties are equal.</li>
     *  <li>
     *  If both properties are generated, then their declaring classes are compared.
     *  The class that is higher in the type hierarchy is considered greater (i.e. parent > child).
     *  </li>
     * </ul>
     * @param properties - a list of properties to reorder (remains unmodified)
     * @return a new list of ordered properties
     */
    public static List<Field> orderedProperties(final List<Field> properties) {
        // sort fieldsAndKeys to achieve an order, where dynamically added properties are last
        // additionally, sort dynamically added properties by their declaring class hierarchy ascending from child
        return properties.stream().sorted((field1, field2) -> {
            final Class<?> field1Owner = field1.getDeclaringClass();
            final Class<?> field2Owner = field2.getDeclaringClass();
            // quick comparison first
            if (field1Owner.equals(field2Owner)) /*field1 == field2*/ return 0;

            final boolean field1Generated = DynamicTypeUtils.isGenerated(field1);
            final boolean field2Generated = DynamicTypeUtils.isGenerated(field2);

            if (field1Generated && field2Generated) {
                // field1Owner is equal to (already checked) or a superclass of field2Owner
                if (field1Owner.isAssignableFrom(field2Owner))      /*field1 < field2*/  return -1;
                // field1Owner is a child of field2Owner
                else if (field2Owner.isAssignableFrom(field1Owner)) /*field1 > field2*/  return 1;
                // unrelated type hierarchies (impossible scenario)
                else                                                /*field1 == field2*/ return 0;
            }
            // both are not generated (fields that exist at compile-time)
            else if (!field1Generated && !field2Generated) /*field1 == field2*/ return 0;
            // only field1 is generated
            else if (field1Generated)                      /*field1 > field2*/  return 1;
            // only field2 is generated
            else                                           /*field1 < field2*/  return -1;
        }).toList();
    }

    /// Returns the original type for the specified type (the type from which it was generated).
    /// A non-structural enhancement of a type, such as a proxy or an instrumented type, has the original type of the type it enhances (see [PropertyTypeDeterminator#stripIfNeeded(Class)]).
    /// So, the original type of a proxy is the same canonical type, whether the proxy enhances that canonical type or a type generated from it.
    /// If the specified type is neither a generated type nor a non-structural enhancement, returns the type itself.
    ///
    @SuppressWarnings("unchecked")
    public static <T extends AbstractEntity<?>> Class<T> getOriginalType(final Class<?> type) {
        return (Class<T>) ORIGINAL_TYPE.get(type);
    }

    /// Creates a new class loader with an optional parent loader.
    ///
    /// The created class loader will be an unsealed instance of [InjectionClassLoader], which allows ByteBuddy to inject
    /// classes into it directly, without having to create a separate child loader.
    ///
    public static InjectionClassLoader newInjectionClassLoader(final @Nullable ClassLoader parent) {
        return new ByteArrayClassLoader(parent, false, Map.of());
    }

    /// The original types of generated types.
    ///
    /// The original type of a non-structural enhancement is that of the type it enhances.
    /// If a given type is neither generated nor a non-structural enhancement, the computation returns the type itself.
    ///
    private static final ClassValue<Class<?>> ORIGINAL_TYPE = new ClassValue<>() {
        @Override
        protected Class<?> computeValue(final Class<?> type) {
            final Class<?> enhancedType = stripIfNeeded(type);
            if (enhancedType != type) {
                return ORIGINAL_TYPE.get(enhancedType);
            }

            final Method getOrigType;
            try {
                getOrigType = type.getMethod(GET_ORIG_TYPE_METHOD_NAME);
            } catch (final NoSuchMethodException ex) {
                if (type.getClassLoader() instanceof DynamicEntityClassLoader) {
                    throw new DynamicEntityClassLoaderException("Generated type [%s] does not have required method [%s].".formatted(type.getName(), GET_ORIG_TYPE_METHOD_NAME));
                }
                else {
                    return type;
                }
            }
            try {
                return (Class<?>) getOrigType.invoke(null);
            } catch (final Exception ex) {
                throw new DynamicEntityClassLoaderException("Could not determine the original type for generated type [%s]".formatted(type.getSimpleName()), ex);
            }
        }
    };

}
