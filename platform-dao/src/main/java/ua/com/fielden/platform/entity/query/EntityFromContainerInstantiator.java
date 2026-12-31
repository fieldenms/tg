package ua.com.fielden.platform.entity.query;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.DynamicPropertyAccess;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.query.exceptions.EntityContainerInstantiationException;

import java.util.*;

import static java.lang.String.format;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.determinePropertyType;

public class EntityFromContainerInstantiator {

    private final EntityFactory entFactory;
    private final EntityFromContainerInstantiatorCache containerInstantiatorCache;
    private final DynamicPropertyAccess dynamicPropertyAccess;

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

            for (final Map.Entry<String, Object> primPropEntry : entityContainer.getPrimitives().entrySet()) {
                if (!justAddedEntity.proxiedPropertyNames().contains(primPropEntry.getKey()) && !ID.equals(primPropEntry.getKey())) {
                    setPropertyValue(justAddedEntity, primPropEntry.getKey(), primPropEntry.getValue(), entityContainer.getResultType());
                }
            }

            for (final Map.Entry<String, ValueContainer> compositePropEntry : entityContainer.getComposites().entrySet()) {
                if (!justAddedEntity.proxiedPropertyNames().contains(compositePropEntry.getKey())) {
                    setPropertyValue(justAddedEntity, compositePropEntry.getKey(), instantiate(compositePropEntry.getValue()), entityContainer.getResultType());
                }
            }

            for (final Map.Entry<String, EntityContainer<? extends AbstractEntity<?>>> entityEntry : entityContainer.getEntities().entrySet()) {
                final String key = entityEntry.getKey();
                if (!justAddedEntity.proxiedPropertyNames().contains(key)) {
                    final Object propValue = determinePropValue(justAddedEntity, key, entityEntry.getValue());
                    setPropertyValue(justAddedEntity, key, propValue, entityContainer.getResultType());
                }
            }

            for (final Map.Entry<String, CollectionContainer<? extends AbstractEntity<?>>> entityEntry : entityContainer.getCollections().entrySet()) {
                if (!justAddedEntity.proxiedPropertyNames().contains(entityEntry.getKey())) {
                    setPropertyValue(justAddedEntity, entityEntry.getKey(), instantiate(entityEntry.getValue().getContainers()), entityContainer.getResultType());
                }
            }

            return justAddedEntity;
        }
    }

    private <R extends AbstractUnionEntity> R instantiateUnion(final EntityContainer<R> entityContainer, final R union) {
        union.beginInitialising();
        // Only union members need be assigned, as other properties are derived from them.
        entityContainer.getEntities().forEach((prop, ec) -> {
            if (!union.proxiedPropertyNames().contains(prop)) {
                final var propValue = determinePropValue(union, prop, ec);
                setPropertyValue(union, prop, propValue, entityContainer.getResultType());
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

    private <R extends AbstractEntity<?>> void setPropertyValue(final R entity, final String propName, final Object propValue, final Class<R> resultType) {
        try {
            if (EntityAggregates.class.equals(resultType) || propValue instanceof Set) {
                entity.set(propName, propValue);
            }
            else {
                dynamicPropertyAccess.writeProperty(entity, propName, propValue);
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
