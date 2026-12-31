package ua.com.fielden.platform.entity.indexer;

import ua.com.fielden.platform.entity.AbstractEntity;

import java.lang.invoke.MethodHandle;

/// Adds caching of property indexes to [PropertyIndexerImpl].
///
/// [ClassValue] is used to avoid creating strong references to generated entity types, so that they can be unloaded.
/// Other forms of cache will not work, as [StandardPropertyIndex] contains [MethodHandle] objects that strongly
/// reference the class (entity type) they belong to.
///
public final class CachingPropertyIndexerImpl extends PropertyIndexerImpl {

    private final ClassValue<StandardPropertyIndex> classPropertyIndex = new ClassValue<>() {
        @SuppressWarnings("unchecked")
        @Override protected StandardPropertyIndex computeValue(final Class<?> type) {
            return CachingPropertyIndexerImpl.super.indexFor((Class<? extends AbstractEntity<?>>) type);
        }
    };

    @Override
    public StandardPropertyIndex indexFor(final Class<? extends AbstractEntity<?>> entityType) {
        return classPropertyIndex.get(entityType);
    }

}
