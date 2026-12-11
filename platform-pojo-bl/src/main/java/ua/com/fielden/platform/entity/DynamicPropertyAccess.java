package ua.com.fielden.platform.entity;

import com.google.inject.Inject;
import jakarta.annotation.Nullable;
import jakarta.inject.Singleton;
import ua.com.fielden.platform.entity.exceptions.DynamicPropertyAccessCriticalError;
import ua.com.fielden.platform.entity.exceptions.EntityException;
import ua.com.fielden.platform.entity.indexer.IPropertyIndexer;
import ua.com.fielden.platform.utils.EntityUtils;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;

import static ua.com.fielden.platform.utils.ArrayUtils.getLast;

/**
 * Provides dynamic name-based access (read & write) to property values of entity instances.
 */
@Singleton
public final class DynamicPropertyAccess {

    public static final String ERR_PROP_ACCESS_INDEX = "Failed to build an index for entity [%s]";
    public static final String ERR_NO_PROP_SETTER = "Failed to resolve setter for property [%s] in entity [%s]";
    public static final String ERR_NO_PROP_GETTER = "Failed to resolve getter for property [%s] in entity [%s]";
    public static final String ERR_NO_VAR_HANDLE = "Failed to resolve VarHandle for property [%s] in entity [%s]";
    public static final String ERR_WRITER_ENTITY_TYPE = "A property writer for entity [%s] cannot write to an entity of type [%s]";

    /// Accesses the specified property.
    /// Fails if the property cannot be located.
    ///
    /// @param entity  entity to read from
    /// @param propPath  property path
    ///
    public Object getProperty(final AbstractEntity<?> entity, final CharSequence propPath) throws Throwable {
        final String[] propsOnPath = EntityUtils.splitPropPathToArray(propPath);
        final AbstractEntity<?> lastPropOwner = lastPropOwner(entity, propsOnPath);
        return lastPropOwner == null ? null : getProperty_(lastPropOwner, getLast(propsOnPath));
    }

    /**
     * Returns an entity that owns the last property in the path.
     * <p>
     * Examples:
     * <pre>
     * (entity, "x")   -> entity
     * (entity, "x.y") -> entity.x
     * </pre>
     */
    private @Nullable AbstractEntity<?> lastPropOwner(final AbstractEntity<?> entity, final String[] path) throws Throwable {
        AbstractEntity<?> localEntity = entity;
        for (int i = 0; i < path.length - 1; i++) {
            localEntity = (AbstractEntity<?>) getProperty_(localEntity, path[i]);
            if (localEntity == null) {
                return null;
            }
        }
        return localEntity;
    }

    /**
     * Helper method for {@link #getProperty(AbstractEntity, CharSequence)}.
     *
     * @param prop  simple property name
     */
    private Object getProperty_(final AbstractEntity<?> entity, final String prop) throws Throwable {
        final Class<? extends AbstractEntity<?>> entityType = (Class<? extends AbstractEntity<?>>) entity.getClass();

        final var getter = indexFor(entityType).getter(prop);
        if (getter == null) {
            throw new EntityException(ERR_NO_PROP_GETTER.formatted(prop, entityType.getTypeName()));
        }

        return getter.invoke(entity);
    }

    /// Assigns the value to the named property in `entity` by invoking its setter.
    /// Fails if the named property cannot be located.
    ///
    /// Unlike [#getProperty(AbstractEntity, CharSequence)], property assignment is supported only for first-level properties.
    ///
    /// @param prop  simple property name
    ///
    public void setProperty(final AbstractEntity<?> entity, final CharSequence prop, final Object value) throws Throwable {
        final Class<? extends AbstractEntity<?>> entityType = (Class<? extends AbstractEntity<?>>) entity.getClass();

        final MethodHandle setter = indexFor(entityType).setter(prop.toString());
        if (setter == null) {
            throw new EntityException(ERR_NO_PROP_SETTER.formatted(prop, entityType.getTypeName()));
        }

        setter.invoke(entity, value);
    }

    /// Assigns the value to the named property in `entity` by writing to the field directly.
    /// Fails if the named property cannot be located or cannot be written to directly.
    /// Properties that cannot be written to directly in union types are: `id`, `key`, `desc`, and common properties.
    ///
    /// Unlike [#getProperty(AbstractEntity, CharSequence)], property assignment is supported only for first-level properties.
    ///
    /// @param prop  simple property name
    ///
    public void writeProperty(final AbstractEntity<?> entity, final CharSequence prop, final Object value) {
        final var entityType = (Class<? extends AbstractEntity<?>>) entity.getClass();
        varHandle(indexFor(entityType), entityType, prop).set(entity, value);
    }

    /// Returns a writer that assigns values to properties of entities whose runtime type is `entityType`, by writing to their fields directly, as [#writeProperty(AbstractEntity, CharSequence, Object)] does.
    /// The writer fails for an entity of any other runtime type, including a subtype of `entityType`, as a subtype may redeclare the fields of properties.
    ///
    /// The property index of `entityType` is resolved once, when the writer is created, and serves all its writes.
    /// This suits writing many properties of many entities of the same type, e.g., when entities are instantiated from retrieved data.
    ///
    /// The writer holds the property index of `entityType`, and with it `entityType` itself, regardless of whether the index remains cached.
    /// Therefore, it should be held only for a bounded scope, such as the instantiation of one batch of retrieved entities, and never in a long-lived structure (a static or singleton field, a `ThreadLocal`).
    ///
    public PropertyWriter propertyWriter(final Class<? extends AbstractEntity<?>> entityType) {
        final var index = indexFor(entityType);
        return (entity, prop, value) -> {
            if (entity.getClass() != entityType) {
                throw new EntityException(ERR_WRITER_ENTITY_TYPE.formatted(entityType.getTypeName(), entity.getClass().getTypeName()));
            }
            varHandle(index, entityType, prop).set(entity, value);
        };
    }

    /// Assigns values to properties of entities.
    /// Writers returned by [#propertyWriter(Class)] write to the property fields directly.
    ///
    @FunctionalInterface
    public interface PropertyWriter {

        /// Assigns the value to the named property of `entity`.
        /// Fails if the named property cannot be located or cannot be assigned.
        ///
        /// @param prop  simple property name
        ///
        void write(AbstractEntity<?> entity, CharSequence prop, @Nullable Object value);

    }

    private IPropertyIndexer.PropertyIndex indexFor(final Class<? extends AbstractEntity<?>> entityType) {
        try {
            return indexer.indexFor(entityType);
        } catch (final Exception ex) {
            throw new DynamicPropertyAccessCriticalError(ERR_PROP_ACCESS_INDEX.formatted(entityType.getTypeName()), ex);
        }
    }

    private static VarHandle varHandle(final IPropertyIndexer.PropertyIndex index, final Class<? extends AbstractEntity<?>> entityType, final CharSequence prop) {
        final var varHandle = index.varHandle(prop.toString());
        if (varHandle == null) {
            throw new EntityException(ERR_NO_VAR_HANDLE.formatted(prop, entityType.getTypeName()));
        }
        return varHandle;
    }

    /**
     * Builds an index for an entity type, internally, to enable efficient dynamic property access.
     * <p>
     * Whether indices are cached depends on the active Guice module bindings.
     * If they are cached, this method can be used to build them ahead of time.
     */
    public void index(final Class<? extends AbstractEntity<?>> entityType) {
        indexer.indexFor(entityType);
    }

    /**
     * @see #index(Class)
     */
    public void index(final Iterable<? extends Class<? extends AbstractEntity<?>>> entityTypes) {
        entityTypes.forEach(this::index);
    }

    // --- Implementation

    private final IPropertyIndexer indexer;

    @Inject
    DynamicPropertyAccess(final IPropertyIndexer indexer) {
        this.indexer = indexer;
    }

}
