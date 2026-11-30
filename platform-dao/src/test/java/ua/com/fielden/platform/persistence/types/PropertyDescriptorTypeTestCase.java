package ua.com.fielden.platform.persistence.types;

import org.hibernate.Session;
import org.hibernate.Transaction;
import org.junit.Test;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.persistence.HibernateUtil;
import ua.com.fielden.platform.sample.domain.ITgWorkOrder;
import ua.com.fielden.platform.sample.domain.TgWorkOrder;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.types.Money;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.entity.AbstractEntity.DESC;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.meta.PropertyDescriptor.fromString;
import static ua.com.fielden.platform.entity.meta.PropertyDescriptor.pd;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.fetch;

/// Tests Hibernate type [PropertyDescriptorType].
///
public class PropertyDescriptorTypeTestCase extends AbstractDaoTestCase {

    private final EntityFactory entityFactory = getInstance(EntityFactory.class);
    
    @Test
    public void property_descriptor_is_restored_correctly() {
        final ITgWorkOrder co = co(TgWorkOrder.class);

        final TgWorkOrder wo = co.findByKeyAndFetch(fetch(TgWorkOrder.class).with("importantProperty").with("vehicle"), "WO_001");
        assertNotNull("Important property should not be null.", wo.getImportantProperty());
        assertEquals("Incorrect important property.", pd(entityFactory, TgWorkOrder.class, "vehicle"), wo.getImportantProperty());
        assertEquals("Vehicle", wo.getImportantProperty().get(KEY));
        assertEquals("Vehicle under repair", wo.getImportantProperty().get(DESC));
    }

    @Test
    public void property_descriptor_is_stored_correctly() {
        final ITgWorkOrder co$ = co$(TgWorkOrder.class);
        
        final TgWorkOrder wo = co$.findByKeyAndFetch(fetch(TgWorkOrder.class).with("importantProperty").with("vehicle"), "WO_002");
        assertNull("Important property should be null.", wo.getImportantProperty());

        final var pd = pd(entityFactory, TgWorkOrder.class, "vehicle");
        wo.setImportantProperty(pd);
        co$.save(wo);

        assertEquals("Important property was not saved correctly.", pd, co$.findByKeyAndFetch(fetch(TgWorkOrder.class).with("importantProperty").with("vehicle"), "WO_002").getImportantProperty());
    }

    @Test
    public void property_descriptor_retrieved_by_EQL_is_created_uninstrumented_even_for_instrumented_owner() {
        final TgWorkOrder wo = co$(TgWorkOrder.class).findByKeyAndFetch(fetch(TgWorkOrder.class).with("importantProperty").with("vehicle"), "WO_001");
        assertTrue(wo.isInstrumented());
        assertFalse(wo.getImportantProperty().isInstrumented());
        assertEquals(pd(entityFactory, TgWorkOrder.class, "vehicle"), wo.getImportantProperty());
    }

    @Test
    public void property_descriptor_loaded_by_Hibernate_is_created_uninstrumented() {
        final Long id = co(TgWorkOrder.class).findByKey("WO_001").getId();

        try (final Session session = getInstance(HibernateUtil.class).getSessionFactory().openSession()) {
            final Transaction tx = session.beginTransaction();
            try {
                final TgWorkOrder wo = session.get(TgWorkOrder.class, id);
                assertFalse(wo.getImportantProperty().isInstrumented());
                assertEquals(TgWorkOrder.class, wo.getImportantProperty().getEntityType());
                assertEquals("vehicle", wo.getImportantProperty().getPropertyName());
                assertEquals("Vehicle", wo.getImportantProperty().get(KEY));
                assertEquals("Vehicle under repair", wo.getImportantProperty().get(DESC));
            } finally {
                tx.rollback();
            }
        }
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();
        save(new_(TgWorkOrder.class, "WO_001", "desc1")
                     .setActCost(Money.zero)
                     .setEstCost(Money.zero)
                     .setYearlyCost(Money.zero)
                     .setImportantProperty(fromString("ua.com.fielden.platform.sample.domain.TgWorkOrder:vehicle", entityFactory, false)));
        save(new_(TgWorkOrder.class, "WO_002", "desc2").setActCost(Money.zero).setEstCost(Money.zero).setYearlyCost(Money.zero));
    }

}