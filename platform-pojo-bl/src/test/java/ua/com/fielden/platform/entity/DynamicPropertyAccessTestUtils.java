package ua.com.fielden.platform.entity;

import ua.com.fielden.platform.entity.indexer.IPropertyIndexer;

/// Creates [DynamicPropertyAccess] with a given [IPropertyIndexer] for tests outside this package, e.g., with an indexer that records the entity types it indexes.
///
public final class DynamicPropertyAccessTestUtils {

    private DynamicPropertyAccessTestUtils() {}

    public static DynamicPropertyAccess dynamicPropertyAccess(final IPropertyIndexer indexer) {
        return new DynamicPropertyAccess(indexer);
    }

}
