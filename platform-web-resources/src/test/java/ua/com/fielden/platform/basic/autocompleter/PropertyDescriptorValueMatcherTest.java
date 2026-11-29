package ua.com.fielden.platform.basic.autocompleter;

import com.google.inject.Inject;
import com.google.inject.Injector;
import org.junit.Test;
import ua.com.fielden.platform.basic.IValueMatcher;
import ua.com.fielden.platform.criteria.generator.ICriteriaGenerator;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.meta.PropertyDescriptor;
import ua.com.fielden.platform.sample.domain.TgCentreDiffSerialisation;
import ua.com.fielden.platform.ui.menu.sample.MiTgCentreDiffSerialisation;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.view.master.EntityMaster;

import java.util.List;

import static java.util.Optional.empty;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static ua.com.fielden.platform.criteria.generator.impl.CriteriaReflector.critName;
import static ua.com.fielden.platform.entity.meta.PropertyDescriptor.pd;
import static ua.com.fielden.platform.entity.meta.PropertyDescriptor.pdTypeFor;
import static ua.com.fielden.platform.web.centre.api.impl.EntityCentreBuilder.centreFor;
import static ua.com.fielden.platform.web.interfaces.ILayout.Device.DESKTOP;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutComposer.mkGridForCentre;

/// Tests [PropertyDescriptor] value matchers, both the fallback ones, which masters and centres create themselves,
/// and the ones that the injector creates for centre criteria configured with a matcher type.
///
public class PropertyDescriptorValueMatcherTest extends AbstractWebResourceWithDaoTestCase {

    /// A matcher type, as declared in applications.
    ///
    public static class CustomMatcher extends AbstractSearchPropertyDescriptorByKeyWithCentreContext<TgCentreDiffSerialisation> {
        public CustomMatcher() {
            super(TgCentreDiffSerialisation.class);
        }
    }

    @Inject private Injector injector;
    @Inject private EntityFactory entityFactory;
    @Inject private ICriteriaGenerator critGenerator;

    @Test
    public void fallback_master_matcher_finds_property_descriptors() {
        final var matcher = new EntityMaster<>(TgCentreDiffSerialisation.class, null, null, injector).createValueMatcher("propertyDescriptorProp");
        assertTrue(matcher instanceof FallbackPropertyDescriptorMatcherWithContext);
        assertFindsDateProp(matcher);
    }

    @Test
    public void fallback_centre_matcher_finds_property_descriptors() {
        final var matcher = centreMatcher("propertyDescriptorProp");
        assertTrue(matcher instanceof FallbackPropertyDescriptorMatcherWithCentreContext);
        assertFindsDateProp(matcher);
    }

    @Test
    public void injected_centre_matcher_finds_property_descriptors() {
        final var matcher = centreMatcher("propertyDescriptorPropCrit");
        assertTrue(matcher instanceof CustomMatcher);
        assertFindsDateProp(matcher);
    }

    /// The matcher of the centre criterion for `property` of [TgCentreDiffSerialisation].
    /// Only `propertyDescriptorPropCrit` is configured with a matcher type.
    ///
    private IValueMatcher<?> centreMatcher(final String property) {
        final var centre = new EntityCentre<>(
                MiTgCentreDiffSerialisation.class,
                centreFor(TgCentreDiffSerialisation.class)
                        .addCrit("propertyDescriptorProp").asMulti().autocompleter(pdTypeFor(TgCentreDiffSerialisation.class)).also()
                        .addCrit("propertyDescriptorPropCrit").asMulti().autocompleter(pdTypeFor(TgCentreDiffSerialisation.class))
                            .withMatcher(CustomMatcher.class)
                        .setLayoutFor(DESKTOP, empty(), mkGridForCentre(2, 1))
                        .addProp("this")
                        .build(),
                injector);
        final var criteriaType = critGenerator.generateCentreQueryCriteria(centre.createDefaultCentre()).getType();
        return centre.createValueMatcherAndContextConfig(criteriaType, critName(TgCentreDiffSerialisation.class, property))._1;
    }

    private void assertFindsDateProp(final IValueMatcher<?> matcher) {
        assertEquals(List.of(pd(entityFactory, TgCentreDiffSerialisation.class, "dateProp")), matcher.findMatches("Date Prop"));
    }

}
