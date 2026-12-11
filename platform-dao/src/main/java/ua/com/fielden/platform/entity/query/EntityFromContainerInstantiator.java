package ua.com.fielden.platform.entity.query;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.DynamicPropertyAccess;
import ua.com.fielden.platform.entity.DynamicPropertyAccess.PropertyWriter;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.query.exceptions.EntityContainerInstantiationException;

import java.util.*;

import static java.lang.String.format;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.determinePropertyType;

public class EntityFromContainerInstantiator {

    /// [EntityAggregates] keeps its values in a map, so they are assigned with [EntityAggregates#set(String, Object)].
    private static final PropertyWriter AGGREGATES_WRITER = (entity, prop, value) -> entity.set(prop.toString(), value);

    private final EntityFactory entFactory;
    private final EntityFromContainerInstantiatorCache containerInstantiatorCache;
    private final DynamicPropertyAccess dynamicPropertyAccess;

    /// Property writers by the runtime type of the entities they write to.
    /// Each writer resolves the property index of its type once, for all entities of that type instantiated by this instantiator.
    ///
    /// The writers are held for as long as this instantiator, which [EntityFetcher] creates for each query result, or for each batch of a streamed result.
    ///
    private final Map<Class<?>, PropertyWriter> writers = new HashMap<>();

    public EntityFromContainerInstantiator(final EntityFactory entFactory, final DynamicPropertyAccess dynamicPropertyAccess) {
        this.entFactory = entFactory;
        this.dynamicPropertyAccess = dynamicPropertyAccess;
        this.containerInstantiatorCache = new EntityFromContainerInstantiatorCache(this);
    }

    public <R extends AbstractEntity<?>> R instantiate(final EntityContainer<R> entContainer) {
        return containerInstantiatorCache.getEntity(entContainer);
    }

    public <R extends AbstractEntity<?>> R instantiateInitially(final EntityContainer<R> entContainer) {
        if (entContainer.getProxiedResultType() == null) {
            return entContainer.isInstrumented()
                    ? entFactory.newEntity(entContainer.getResultType(), entContainer.getId())
                    : EntityFactory.newPlainEntity(entContainer.getResultType(), entContainer.getId());
        }

        return entContainer.isInstrumented()
                ? entFactory.newEntity(entContainer.getProxiedResultType(), entContainer.getId())
                : EntityFactory.newPlainEntity(entContainer.getProxiedResultType(), entContainer.getId());
    }

    @SuppressWarnings("unchecked")
    public <R extends AbstractEntity<?>> R instantiateFully(final EntityContainer<R> entityContainer, final R justAddedEntity) {
        if (justAddedEntity instanceof AbstractUnionEntity union) {
            return (R) instantiateUnion((EntityContainer<AbstractUnionEntity>) entityContainer, union);
        }
        else {
            justAddedEntity.beginInitialising();
            final var writer = propertyWriter(justAddedEntity, entityContainer.getResultType());

            for (final Map.Entry<String, Object> primPropEntry : entityContainer.getPrimitives().entrySet()) {
                if (!justAddedEntity.proxiedPropertyNames().contains(primPropEntry.getKey()) && !ID.equals(primPropEntry.getKey())) {
                    setPropertyValue(writer, justAddedEntity, primPropEntry.getKey(), primPropEntry.getValue(), entityContainer.getResultType());
                }
            }

            for (final Map.Entry<String, ValueContainer> compositePropEntry : entityContainer.getComposites().entrySet()) {
                if (!justAddedEntity.proxiedPropertyNames().contains(compositePropEntry.getKey())) {
                    setPropertyValue(writer, justAddedEntity, compositePropEntry.getKey(), instantiate(compositePropEntry.getValue()), entityContainer.getResultType());
                }
            }

            for (final Map.Entry<String, EntityContainer<? extends AbstractEntity<?>>> entityEntry : entityContainer.getEntities().entrySet()) {
                final String key = entityEntry.getKey();
                if (!justAddedEntity.proxiedPropertyNames().contains(key)) {
                    final Object propValue = determinePropValue(justAddedEntity, key, entityEntry.getValue());
                    setPropertyValue(writer, justAddedEntity, key, propValue, entityContainer.getResultType());
                }
            }

            for (final Map.Entry<String, CollectionContainer<? extends AbstractEntity<?>>> entityEntry : entityContainer.getCollections().entrySet()) {
                if (!justAddedEntity.proxiedPropertyNames().contains(entityEntry.getKey())) {
                    setPropertyValue(writer, justAddedEntity, entityEntry.getKey(), instantiate(entityEntry.getValue().getContainers()), entityContainer.getResultType());
                }
            }

            return justAddedEntity;
        }
    }

    private <R extends AbstractUnionEntity> R instantiateUnion(final EntityContainer<R> entityContainer, final R union) {
        union.beginInitialising();
        final var writer = propertyWriter(union, entityContainer.getResultType());
        // Only union members need be assigned, as other properties are derived from them.
        entityContainer.getEntities().forEach((prop, ec) -> {
            if (!union.proxiedPropertyNames().contains(prop)) {
                final var propValue = determinePropValue(union, prop, ec);
                setPropertyValue(writer, union, prop, propValue, entityContainer.getResultType());
                if (propValue != null) {
                    union.ensureUnion(prop);
                }
            }
        });
        return union;
    }

    private Object instantiate(final ValueContainer valueContainer) {
        return valueContainer.getHibType().instantiate(valueContainer.getPrimitives());
    }

    private <R extends AbstractEntity<?>> Collection<R> instantiate(final List<EntityContainer<R>> containers) {
        final SortedSet<R> result = new TreeSet<>();
        for (final EntityContainer<R> container : containers) {
            if (!container.notYetInitialised()) {
                result.add(instantiate(container));
            }
        }

        return result;
    }

    private <R extends AbstractEntity<?>> Object determinePropValue(final R owningEntity, final String propName, final EntityContainer<? extends AbstractEntity<?>> entityContainer) {
        if (entityContainer.isEmpty()) {
            return null;
        } else {
            return containerInstantiatorCache.getEntity(entityContainer);
        }
    }

    /// Returns a writer that assigns retrieved values to properties of `entity`.
    /// Values of entities other than [EntityAggregates] are written to their fields directly.
    ///
    @SuppressWarnings("unchecked")
    private PropertyWriter propertyWriter(final AbstractEntity<?> entity, final Class<?> resultType) {
        return EntityAggregates.class.equals(resultType)
               ? AGGREGATES_WRITER
               : writers.computeIfAbsent(entity.getClass(), type -> dynamicPropertyAccess.propertyWriter((Class<? extends AbstractEntity<?>>) type));
    }

    private <R extends AbstractEntity<?>> void setPropertyValue(final PropertyWriter writer, final R entity, final String propName, final Object propValue, final Class<R> resultType) {
        try {
            if (propValue instanceof Set) {
                entity.set(propName, propValue);
            }
            else {
                writer.write(entity, propName, propValue);
            }
        } catch (final Exception ex) {
            throw new EntityContainerInstantiationException(
                    format("Cannot assign value of type [%s] to property [%s.%s] of type [%s]. Value: %s.",
                           propValue != null ? propValue.getClass().getTypeName() : "null",
                           resultType.getSimpleName(), propName, determinePropertyType(resultType, propName),
                           propValue),
                    ex);
        }
    }

}
