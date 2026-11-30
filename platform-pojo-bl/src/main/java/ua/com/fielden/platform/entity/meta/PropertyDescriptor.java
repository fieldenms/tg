package ua.com.fielden.platform.entity.meta;

import jakarta.annotation.Nullable;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.entity.exceptions.EntityException;
import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;
import ua.com.fielden.platform.entity.factory.EntityFactory;

import java.lang.reflect.Field;
import java.util.Optional;

import static java.lang.String.format;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.entity.exceptions.InvalidArgumentException.requireNotNullArgument;
import static ua.com.fielden.platform.reflection.TitlesDescsGetter.getTitleAndDesc;
import static ua.com.fielden.platform.reflection.TitlesDescsGetter.nonBlankPropertyTitle;
import static ua.com.fielden.platform.utils.EntityUtils.equalsEx;
import static ua.com.fielden.platform.utils.EntityUtils.isIntrospectionDenied;

/**
 * A class that describes entity property. It is like {@link Field}, but for types descendant from {@link AbstractEntity} and simpler holding only property name and description.
 * <p>
 * It does not overlap with {@link MetaProperty} in any way since the latter represents a property of an actual entity instance whereas this one represents a property description
 * as determined from an entity class.
 * <p>
 * Due to the fact that this class is itself derived from {@link AbstractEntity} it can be used, for example, for implementation of a value matcher and autocompletion (this was the
 * original purpose).
 * <p>
 * The following is the meaning behind class fields
 * <ul>
 * <li><code>key</key> -- holds property title
 * <li><code>desc</key> -- holds property description
 * <li><code>entityType</key> -- class of the enclosing entity type
 * <li><code>propertyName</key> -- the name of the property as present in the enclosing entity type
 * </ul>
 *
 * @author TG Team
 *
 */
@KeyType(String.class)
@KeyTitle(value = "Property", desc = "Property title")
@DescTitle(value = "Description", desc = "Property description")
public class PropertyDescriptor<T extends AbstractEntity<?>> extends AbstractEntity<String> {

    private static final Logger LOGGER = getLogger(PropertyDescriptor.class);

    private static final String ERR_INTROSPECTION_DENIED = "Introspection is denied for [%s.%s].";
    public static final String ERR_COULD_NOT_BE_CREATED = "PropertyDescriptor could not be created from value [%s].";

    private Class<T> entityType;
    private String propertyName;

    @IsProperty
    @Title(value = "Property", desc = "Property title")
    @SkipDefaultStringKeyMemberValidation
    private String key;

    /// Default constructor is required for serialisation.
    ///
    protected PropertyDescriptor() {
        super(null, null, null);
    }

    /// Instantiates a property descriptor based on the provided entity type and property name.
    ///
    /// @param propertyName  simple name of the property of the specified entity type
    ///
    /// @deprecated Visibility will be reduced to `protected`.
    ///             Use the static method that requires a factory, [#pd(EntityFactory, Class, CharSequence)].
    ///
    @Deprecated(forRemoval = true)
    public PropertyDescriptor(final Class<T> entityType, final CharSequence propertyName) {
        validateArguments(entityType, propertyName);

        setKey(nonBlankPropertyTitle(propertyName, entityType));
        setDesc(getTitleAndDesc(propertyName, entityType).getValue());
        this.entityType = entityType;
        this.propertyName = propertyName.toString();
    }

    /// @deprecated Visibility will be reduced to `protected`.
    ///             Use the static method that requires a factory, [#pd(EntityFactory, Class, CharSequence)].
    ///
    @Deprecated(forRemoval = true)
    public PropertyDescriptor(final Class<T> entityType, final String propertyName) {
        this(entityType, (CharSequence) propertyName);
    }

    /// Creates an uninstrumented [PropertyDescriptor].
    ///
    /// @deprecated Use the overload that requires a factory, [#pd(EntityFactory, Class, CharSequence)].
    ///             This method uses `new` to instantiate [PropertyDescriptor], which is discouraged.
    ///
    @Deprecated(forRemoval = true)
    public static <T extends AbstractEntity<?>> PropertyDescriptor<T> pd(final Class<T> entityType, final String propName) {
        return new PropertyDescriptor<>(entityType, propName);
    }

    /// Creates an uninstrumented [PropertyDescriptor].
    ///
    /// @deprecated Use the overload that requires a factory, [#pd(EntityFactory, Class, CharSequence)].
    ///             This method uses `new` to instantiate [PropertyDescriptor], which is discouraged.
    ///
    @Deprecated(forRemoval = true)
    public static <T extends AbstractEntity<?>> PropertyDescriptor<T> pd(final Class<T> entityType, final CharSequence propName) {
        return new PropertyDescriptor<>(entityType, propName);
    }

    /// Creates an uninstrumented [PropertyDescriptor].
    ///
    public static <T extends AbstractEntity<?>> PropertyDescriptor<T> pd(final EntityFactory factory, final Class<T> entityType, final CharSequence propertyName) {
        validateArguments(entityType, propertyName);
        final var pd = factory.newEntityLightweight(PropertyDescriptor.class, null);
        pd.setKey(nonBlankPropertyTitle(propertyName, entityType));
        pd.setDesc(getTitleAndDesc(propertyName, entityType).getValue());
        pd.entityType = entityType;
        pd.propertyName = propertyName.toString();
        return pd;
    }

    /// A convenience factory method to produce a parameterised class [PropertyDescriptor] for the specified entity type.
    ///
    public static <T extends AbstractEntity<?>> Class<PropertyDescriptor<T>> pdTypeFor(final Class<T> entityType) {
        return (Class) PropertyDescriptor.class;
    }

    public Class<T> getEntityType() {
        return entityType;
    }

    public String getPropertyName() {
        return propertyName;
    }

    @Observable
    @Override
    public PropertyDescriptor setKey(final String key) {
        this.key = key;
        return this;
    }

    @Override
    public String getKey() {
        return key;
    }

    @Override
    public String toString() {
        return entityType.getName() + ":" + propertyName;
    }

    @Override
    public int hashCode() {
        return entityType.hashCode() * 31 + propertyName.hashCode() + 23;
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        
        if (!(obj instanceof PropertyDescriptor)) {
            return false;
        }
        
        final PropertyDescriptor<?> that = (PropertyDescriptor<?>) obj;
        return equalsEx(this.entityType, that.entityType) && equalsEx(this.propertyName, that.propertyName);
    }

    /// Creates a [PropertyDescriptor] from the specified string representation.
    ///
    /// @deprecated Use the overload that requires a factory, [#fromString(String, EntityFactory, boolean)].
    ///             This method uses `new` to instantiate [PropertyDescriptor], which is discouraged.
    ///
    @Deprecated(forRemoval = true)
    public static <T extends AbstractEntity<?>> PropertyDescriptor<T> fromString(final String str) {
        return fromString(str, Optional.empty());
    }

    /// Creates a [PropertyDescriptor] from the specified string representation.
    ///
    /// @param maybeFactory if present, the property descriptor will be created instrumented using the factory.
    ///                     Otherwise, it will be created using `new`, which is discouraged.
    ///
    /// @deprecated Use the overload that requires a factory, [#fromString(String, EntityFactory, boolean)].
    ///             This method permits the factory to be absent, resulting in the property descriptor instantiated with `new`,
    ///             which is discouraged.
    ///
    @Deprecated(forRemoval = true)
    public static <T extends AbstractEntity<?>> PropertyDescriptor<T> fromString(final String str, final Optional<EntityFactory> maybeFactory) {
        return maybeFactory
                .map(factory -> PropertyDescriptor.<T>fromString_(str, factory, true))
                .orElseGet(() -> fromString_(str, null, false));
    }

    /// Creates a [PropertyDescriptor] from the specified string representation.
    ///
    /// @param instrument  whether the property descriptor will be instrumented
    ///
    public static <T extends AbstractEntity<?>> PropertyDescriptor<T> fromString(
            final String str,
            final EntityFactory factory,
            final boolean instrument)
    {
        requireNotNullArgument(factory, "factory");
        return fromString_(str, factory, instrument);
    }

    @SuppressWarnings("unchecked")
    private static <T extends AbstractEntity<?>> PropertyDescriptor<T> fromString_(
            final String str,
            final @Nullable EntityFactory factory,
            final boolean instrument)
    {
        requireNotNullArgument(str, "str");
        if (factory == null && instrument) {
            throw new InvalidArgumentException("Instrumentation was requested, but no factory was provided.");
        }

        try {
            final String[] parts = str.split(":");
            final Class<T> entityType = (Class<T>) Class.forName(parts[0]);
            final String propertyName = parts[1];

            validateArguments(entityType, propertyName);

            // If a property title is explicitly set to a blank string, the value of PropertyDescriptor.key will be null,
            // which will cause an error during retrieval with EQL. To prevent this, let's always use a non-blank title.
            final String propTitle = nonBlankPropertyTitle(propertyName, entityType);

            final PropertyDescriptor<T> pd = factory == null
                    ? new PropertyDescriptor<>()
                    : (instrument ? factory.newByKey(PropertyDescriptor.class, propTitle) : factory.newEntityLightweight(PropertyDescriptor.class, null));
            pd.setKey(propTitle);
            pd.setDesc(getTitleAndDesc(propertyName, entityType).getValue());
            pd.entityType = entityType;
            pd.propertyName = propertyName;
            return pd;
        } catch (final Exception ex) {
            final String msg = format(ERR_COULD_NOT_BE_CREATED, str);
            LOGGER.error(msg, ex);
            throw EntityException.wrapIfNecessary(msg, ex);
        }
    }

    /**
     * Validates the property being modelled by a property desctiptor.
     * This method must always be called during initialisation.
     */
    private static void validateArguments(final Class<? extends AbstractEntity<?>> entityType, final CharSequence property) {
        if (isIntrospectionDenied(entityType, property)) {
            throw new InvalidArgumentException(ERR_INTROSPECTION_DENIED.formatted(entityType.getSimpleName(), property));
        }
    }

}
