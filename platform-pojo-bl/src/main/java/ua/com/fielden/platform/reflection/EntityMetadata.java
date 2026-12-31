package ua.com.fielden.platform.reflection;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.util.concurrent.ExecutionError;
import com.google.common.util.concurrent.UncheckedExecutionException;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.SkipEntityExistsValidation;
import ua.com.fielden.platform.entity.exceptions.EntityDefinitionException;
import ua.com.fielden.platform.entity.validation.annotation.SupportsEntityExistsValidation;
import ua.com.fielden.platform.reflection.exceptions.ReflectionException;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.ExecutionException;

import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.reflection.AnnotationReflector.getAnnotation;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.stripIfNeeded;
import static ua.com.fielden.platform.utils.EntityUtils.*;

/// A set of utility functions to obtain metadata that is required (mainly) to instantiating instrumented entities.
/// The main goal of these functions in comparison the approach that existed before, is the memoization of entity metadata for efficient reuse.
///
public class EntityMetadata {
    private static final Logger LOGGER = getLogger(EntityMetadata.class);

    public static final String MSG_ENTITY_METADATA_BUILT = "Entity metadata built: entities [%s], properties [%s].";
    public static final String ERR_KEY_TYPE_IS_MISSING = "Entity [%s] is not fully defined -- key type is missing.";
    public static final String ERR_DETERMINING_PROPERTY_TYPE = "Could not determine type for property [%s] of entity [%s].";
    public static final String ERR_ENTITY_EXISTS_VALIDATION_APPLICABILITY = "Could not determine applicability of EntityExists validation for property [%s] of entity [%s].";

    private EntityMetadata() {}

    /// Builds metadata for domain entities.
    /// Doing this at the application startup time should result in improved performance related to accessing entity metadata.
    ///
    public static void build(final IApplicationDomainProvider domainProvider) {
        long typeCount = 0;
        long propCount = 0;
        for (final Class<? extends AbstractEntity<?>> entityType : domainProvider.entityTypes()) {
            keyTypeInfo(entityType);
            final List<Field> fields = Finder.findRealProperties(entityType);
            for (final Field field : fields) { // for each property field
                propCount++;
                determinePropType(entityType, field);
            }
            typeCount++;
        }
        final long builtTypeCount = typeCount, builtPropCount = propCount;
        LOGGER.info(() -> MSG_ENTITY_METADATA_BUILT.formatted(builtTypeCount, builtPropCount));
    }

    /// Determines the type of property KEY.
    ///
    public static Class<? extends Comparable<?>> keyTypeInfo(final Class<? extends AbstractEntity<?>> entityType) {
        return CLASS_KEY_TYPE.get(entityType);
    }

    private static final ClassValue<Class<? extends Comparable<?>>> CLASS_KEY_TYPE = new ClassValue<>() {
        @Override
        protected Class<? extends Comparable<?>> computeValue(final Class<?> type) {
            final var keyType = AnnotationReflector.getKeyType(type);
            if (keyType == null) {
                throw new EntityDefinitionException(ERR_KEY_TYPE_IS_MISSING.formatted(type.getName()));
            }
            return keyType;
        }
    };

    /// Determines property type.
    ///
    public static Class<?> determinePropType(final Class<? extends AbstractEntity<?>> entityType, final Field field) {
       try {
           return CLASS_PROP_TYPE_CACHE.get(entityType)
                   .get(field.getName(), () -> KEY.equals(field.getName()) ? keyTypeInfo(entityType) : stripIfNeeded(field.getType()));
        } catch (final ExecutionException | UncheckedExecutionException | ExecutionError ex) {
            throw new ReflectionException(ERR_DETERMINING_PROPERTY_TYPE.formatted(field.getName(), entityType.getName()), ex.getCause());
        }
    }

    private static final ClassValue<Cache<String, Class<?>>> CLASS_PROP_TYPE_CACHE = new ClassValue<>() {
        @Override
        protected Cache<String, Class<?>> computeValue(final Class<?> type) {
            return CacheBuilder.newBuilder().initialCapacity(10).concurrencyLevel(50).build();
        }
    };

    /// Determines whether entity exists validation is applicable for the provided type and property.
    ///
    public static boolean isEntityExistsValidationApplicable(final Class<? extends AbstractEntity<?>> entityType, final Field prop) {
        try {
            return CLASS_ENTITY_EXISTS_APPLICABLE_CACHE.get(entityType)
                    .get(prop.getName(), () -> {
                        final Class<?> propType = determinePropType(entityType, prop);
                        final var seevAnnotation = getAnnotation(prop, SkipEntityExistsValidation.class);
                        final boolean doNotSkipEntityExistsValidation = seevAnnotation == null || seevAnnotation.skipActiveOnly() || seevAnnotation.skipNew();
                        return doNotSkipEntityExistsValidation && (isPersistentEntityType(propType) || isPropertyDescriptor(propType) || isSupportsEntityExistsValidation(propType) || isUnionEntityType(propType));
                    });
        } catch (final ExecutionException | UncheckedExecutionException | ExecutionError ex) {
            throw new ReflectionException(ERR_ENTITY_EXISTS_VALIDATION_APPLICABILITY.formatted(prop.getName(), entityType.getName()), ex.getCause());
        }
    }

    private static final ClassValue<Cache<String, Boolean>> CLASS_ENTITY_EXISTS_APPLICABLE_CACHE = new ClassValue<>() {
        @Override
        protected Cache<String, Boolean> computeValue(final Class<?> type) {
            return CacheBuilder.newBuilder().initialCapacity(10).concurrencyLevel(50).build();
        }
    };

    private static boolean isSupportsEntityExistsValidation(final Class<?> propType) {
        return getAnnotation(propType, SupportsEntityExistsValidation.class) != null;
    }

}
