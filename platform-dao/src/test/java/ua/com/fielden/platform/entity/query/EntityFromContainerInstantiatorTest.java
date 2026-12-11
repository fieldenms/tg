package ua.com.fielden.platform.entity.query;

import org.junit.Test;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.DynamicPropertyAccess.PropertyWriter;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.indexer.PropertyIndexerImpl;
import ua.com.fielden.platform.sample.domain.TgAuthor;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.entity.DynamicPropertyAccessTestUtils.dynamicPropertyAccess;

/// Assignment of retrieved values by [EntityFromContainerInstantiator].
///
/// The instantiator assigns values with one [PropertyWriter] per runtime entity type, which resolves the property index of its type once.
/// Values of [EntityAggregates] are assigned with [EntityAggregates#set(String, Object)], which requires no property index.
/// These tests record the entity types whose property index is resolved.
///
public class EntityFromContainerInstantiatorTest extends AbstractDaoTestCase {

    private final List<Class<? extends AbstractEntity<?>>> indexedTypes = new ArrayList<>();
    private final PropertyIndexerImpl indexer = new PropertyIndexerImpl();
    private final EntityFromContainerInstantiator instantiator = new EntityFromContainerInstantiator(
            getInstance(EntityFactory.class),
            dynamicPropertyAccess(type -> {
                indexedTypes.add(type);
                return indexer.indexFor(type);
            }));

    @Test
    public void property_index_is_resolved_once_for_all_entities_of_the_same_runtime_type() {
        final var author1 = instantiator.instantiate(authorContainer(1L, "Stephenson"));
        final var author2 = instantiator.instantiate(authorContainer(2L, "Gibson"));

        assertSame(author1.getClass(), author2.getClass());
        assertEquals(List.of(author1.getClass()), indexedTypes);
        assertEquals("Stephenson", author1.getSurname());
        assertEquals("Gibson", author2.getSurname());
    }

    @Test
    public void property_index_is_resolved_once_for_each_runtime_type_of_the_same_entity_type() {
        final var plain1 = instantiator.instantiate(authorContainer(1L, "Stephenson"));
        final var instrumented1 = instantiator.instantiate(authorContainer(2L, "Gibson").mkInstrumented());
        final var plain2 = instantiator.instantiate(authorContainer(3L, "Sterling"));
        final var instrumented2 = instantiator.instantiate(authorContainer(4L, "Rucker").mkInstrumented());

        assertNotSame(plain1.getClass(), instrumented1.getClass());
        assertEquals(List.of(plain1.getClass(), instrumented1.getClass()), indexedTypes);
        assertEquals("Stephenson", plain1.getSurname());
        assertEquals("Gibson", instrumented1.getSurname());
        assertEquals("Sterling", plain2.getSurname());
        assertEquals("Rucker", instrumented2.getSurname());
    }

    @Test
    public void values_of_entity_aggregates_are_assigned_without_resolving_a_property_index() {
        final var container = new EntityContainer<>(EntityAggregates.class);
        container.getPrimitives().put("total", 42);

        final var aggregates = instantiator.instantiate(container);

        assertEquals(Integer.valueOf(42), aggregates.get("total"));
        assertEquals(List.of(), indexedTypes);
    }

    private static EntityContainer<TgAuthor> authorContainer(final Long id, final String surname) {
        final var container = new EntityContainer<>(TgAuthor.class);
        container.getPrimitives().put(ID, id);
        container.getPrimitives().put("surname", surname);
        return container;
    }

}
