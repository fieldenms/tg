package ua.com.fielden.platform.entity_centre.review.development;

import static org.junit.Assert.assertEquals;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.Test;

import com.google.inject.Injector;

import ua.com.fielden.platform.domaintree.ICalculatedProperty.CalculatedPropertyAttribute;
import ua.com.fielden.platform.domaintree.IDomainTreeEnhancer;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer;
import ua.com.fielden.platform.domaintree.centre.impl.CentreDomainTreeManagerAndEnhancer;
import ua.com.fielden.platform.domaintree.testing.MasterEntity;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity_centre.review.criteria.AuthorisationTestEntity;
import ua.com.fielden.platform.entity_centre.review.criteria.EntityQueryCriteriaUtils;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.security.interception.AuthenticationTestIocModule;
import ua.com.fielden.platform.test.CommonEntityTestIocModuleWithPropertyFactory;
import ua.com.fielden.platform.test.EntityTestIocModuleWithPropertyFactory;
import ua.com.fielden.platform.utils.Pair;

public class EntityQueryUtilsTest {

    @SuppressWarnings("serial")
    private final static ICentreDomainTreeManagerAndEnhancer cdtme = new CentreDomainTreeManagerAndEnhancer(createFactory(), new HashSet<Class<?>>() {
        {
            add(MasterEntity.class);
        }
    });

    private static EntityFactory createFactory() {
        final EntityTestIocModuleWithPropertyFactory module = new CommonEntityTestIocModuleWithPropertyFactory();
        final Injector injector = new ApplicationInjectorFactory().add(module).add(new AuthenticationTestIocModule()).getInjector();
        return injector.getInstance(EntityFactory.class);
    }

    static {
        final IDomainTreeEnhancer dte = cdtme.getEnhancer();
        dte.addCalculatedProperty(MasterEntity.class, "", "3 + integerProp", "firstCalcWithoutOrigin", "firstCalcWithoutOrigin", CalculatedPropertyAttribute.NO_ATTR, null, IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "", "3 + integerProp", "firstCalc", "firstCalc", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "", "SUM(integerProp)", "sumInt", "Int Summary", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "", "AVG(integerProp)", "avgInt", "Int Average", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "entityProp.mutablyCheckedProp", "3 + integerProp", "secondCalc", "secondCalc", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "entityProp.mutablyCheckedProp", "SUM(integerProp)", "mutIntSum", "Integer another summary", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "entityProp.entityProp.simpleEntityProp", "3 + integerProp", "thirdCalc", "thirdCalc", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "entityProp.entityProp.simpleEntityProp", "SUM(integerProp)", "propIntSum", "Property int summary", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "entityProp.entityProp.simpleEntityProp", "AVG(integerProp)", "propIntAvg", "Property Int average", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.addCalculatedProperty(MasterEntity.class, "entityProp.entityProp.simpleEntityProp", "MIN(integerProp)", "propIntMin", "Property Int minimum", CalculatedPropertyAttribute.NO_ATTR, "integerProp", IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        dte.apply();

        cdtme.getSecondTick().check(MasterEntity.class, "", true);
        cdtme.getSecondTick().check(MasterEntity.class, "stringProp", true);
        cdtme.getSecondTick().check(MasterEntity.class, "firstCalcWithoutOrigin", true);
        cdtme.getSecondTick().check(MasterEntity.class, "firstCalc", true);
        cdtme.getSecondTick().check(MasterEntity.class, "sumInt", true);
        cdtme.getSecondTick().check(MasterEntity.class, "avgInt", true);
        cdtme.getSecondTick().check(MasterEntity.class, "entityProp.mutablyCheckedProp", true);
        cdtme.getSecondTick().check(MasterEntity.class, "entityProp.mutablyCheckedProp.integerProp", true);
        cdtme.getSecondTick().check(MasterEntity.class, "entityProp.mutablyCheckedProp.secondCalc", true);
        cdtme.getSecondTick().check(MasterEntity.class, "mutIntSum", true);
        cdtme.getSecondTick().check(MasterEntity.class, "entityProp.entityProp.simpleEntityProp", true);
        cdtme.getSecondTick().check(MasterEntity.class, "entityProp.entityProp.simpleEntityProp.integerProp", true);
        cdtme.getSecondTick().check(MasterEntity.class, "entityProp.entityProp.simpleEntityProp.thirdCalc", true);
        cdtme.getSecondTick().check(MasterEntity.class, "propIntSum", true);
        cdtme.getSecondTick().check(MasterEntity.class, "propIntAvg", true);
        cdtme.getSecondTick().check(MasterEntity.class, "propIntMin", true);

        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "stringProp");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "stringProp");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "firstCalc");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.mutablyCheckedProp");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.mutablyCheckedProp.integerProp");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.mutablyCheckedProp.integerProp");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.mutablyCheckedProp.secondCalc");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.mutablyCheckedProp.secondCalc");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.entityProp.simpleEntityProp");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.entityProp.simpleEntityProp");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.entityProp.simpleEntityProp.integerProp");
        cdtme.getSecondTick().toggleOrdering(MasterEntity.class, "entityProp.entityProp.simpleEntityProp.thirdCalc");
    }

    @Test
    public void test_that_separateFetchFromTotalsProperties_works() {
        final Set<String> expectedFetchProperties = new HashSet<>();
        expectedFetchProperties.add("");
        expectedFetchProperties.add("stringProp");
        expectedFetchProperties.add("firstCalc");
        expectedFetchProperties.add("entityProp.mutablyCheckedProp");
        expectedFetchProperties.add("entityProp.mutablyCheckedProp.integerProp");
        expectedFetchProperties.add("entityProp.mutablyCheckedProp.secondCalc");
        expectedFetchProperties.add("entityProp.entityProp.simpleEntityProp");
        expectedFetchProperties.add("entityProp.entityProp.simpleEntityProp.integerProp");
        expectedFetchProperties.add("entityProp.entityProp.simpleEntityProp.thirdCalc");
        expectedFetchProperties.add("firstCalcWithoutOrigin");
        final Set<String> expectedTotalProperties = new HashSet<>();
        expectedTotalProperties.add("mutIntSum");
        expectedTotalProperties.add("propIntSum");
        expectedTotalProperties.add("propIntAvg");
        expectedTotalProperties.add("propIntMin");

        assertEquals("Separate properties doesn't work correctly", new Pair<>(expectedFetchProperties, expectedTotalProperties), EntityQueryCriteriaUtils.separateFetchAndTotalProperties(MasterEntity.class, cdtme.getSecondTick(), cdtme.getEnhancer()));
    }

    @Test
    public void totals_of_columns_that_the_user_may_not_read_are_left_out() {
        final var centre = createCentreWithTotals(
                new Total("", "COUNT(SELF)", "totalCount"),
                new Total("authorisedProp", "SUM(authorisedProp)", "sumOfAuthorised"),
                new Total("unauthorisedProp", "SUM(unauthorisedProp)", "sumOfUnauthorised"),
                new Total("unauthorisedProp", "MAX(unauthorisedProp)", "maxOfUnauthorised"));

        assertEquals(Set.of("totalCount", "sumOfAuthorised"), separate(centre).getValue());
    }

    @Test
    public void a_total_is_authorised_by_its_column_and_not_by_the_properties_in_its_expression() {
        final var centre = createCentreWithTotals(
                new Total("authorisedProp", "SUM(unauthorisedProp)", "sumInAuthorisedColumn"),
                new Total("unauthorisedProp", "SUM(authorisedProp)", "sumInUnauthorisedColumn"));

        assertEquals(Set.of("sumInAuthorisedColumn"), separate(centre).getValue());
    }

    @Test
    public void there_are_no_totals_if_all_of_them_belong_to_columns_that_the_user_may_not_read() {
        final var centre = createCentreWithTotals(new Total("unauthorisedProp", "SUM(unauthorisedProp)", "sumOfUnauthorised"));

        assertEquals(Set.of(), separate(centre).getValue());
    }

    private record Total(String column, String expression, String name) {}

    /// Creates a centre with columns for the entity itself and both of its guarded properties, and with the specified totals.
    ///
    private static ICentreDomainTreeManagerAndEnhancer createCentreWithTotals(final Total... totals) {
        final var centre = new CentreDomainTreeManagerAndEnhancer(createFactory(), Set.of(AuthorisationTestEntity.class));
        for (final var total : totals) {
            centre.getEnhancer().addCalculatedProperty(
                    AuthorisationTestEntity.class, "", total.expression, total.name, total.name, CalculatedPropertyAttribute.NO_ATTR,
                    total.column.isEmpty() ? "SELF" : total.column,
                    IsProperty.DEFAULT_PRECISION, IsProperty.DEFAULT_SCALE);
        }
        centre.getEnhancer().apply();
        Stream.concat(Stream.of("", "authorisedProp", "unauthorisedProp"), Stream.of(totals).map(Total::name))
                .forEach(property -> centre.getSecondTick().check(AuthorisationTestEntity.class, property, true));
        return centre;
    }

    private static Pair<Set<String>, Set<String>> separate(final ICentreDomainTreeManagerAndEnhancer centre) {
        return EntityQueryCriteriaUtils.separateFetchAndTotalProperties(AuthorisationTestEntity.class, centre.getSecondTick(), centre.getEnhancer());
    }

}
