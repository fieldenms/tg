package ua.com.fielden.platform.expression.dsl;

import org.junit.Test;
import ua.com.fielden.platform.dsl.DslCompletion;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.query.QueryProcessingModel;
import ua.com.fielden.platform.entity.query.exceptions.EqlException;
import ua.com.fielden.platform.eql.meta.EqlTestCase;
import ua.com.fielden.platform.eql.meta.query.QuerySourceItemForComponentType;
import ua.com.fielden.platform.expression.ExpressionText2ModelConverter;
import ua.com.fielden.platform.meta.EntityMetadata;
import ua.com.fielden.platform.reflection.Finder;
import ua.com.fielden.platform.sample.domain.TgReVehicleModel;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.test.PlatformTestDomainTypes;
import ua.com.fielden.platform.test.entities.TgEntityWithManyPropTypes;
import ua.com.fielden.platform.types.Money;

import java.lang.reflect.Field;
import java.util.*;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toSet;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.expression.dsl.AbstractExpressionSupport.PROPERTY_KIND;

/// Verifies that [AbstractExpressionSupport] is aligned with EQL, as it determines by itself which properties queries can use.
///
public class ExpressionSupportInQueriesTest extends EqlTestCase {

    /// Properties that are not yielded by the model of their synthetic entity, although they are not selection criteria.
    private static final Set<String> NOT_YIELDED = Set.of("TgReVehicleModel.noYieldIntProp", "TgReVehicleModel.ordinaryIntProp");

    @Test
    public void every_accepted_name_can_be_used_in_queries() {
        final var accepted = new TreeSet<String>();
        final var unusable = new TreeSet<String>();
        for (final var type : persistentAndSyntheticTypes()) {
            final var support = new Support(type);
            for (final var name : names(support)) {
                if (support.analyse(null, "expression", name).problems().isEmpty()) {
                    final var fullName = "%s.%s".formatted(type.getSimpleName(), name);
                    accepted.add(fullName);
                    if (!canBeQueried(type, name)) {
                        unusable.add(fullName);
                    }
                }
            }
        }
        assertEquals(NOT_YIELDED, unusable);
        assertTrue(accepted.containsAll(Set.of("TgVehicle.price", "TgVehicle.price.amount", "TgVehicle.lastFuelUsage.qty", "TgVehicle.maxReading",
                                               "TgBogie.location.workshop", "TgReVehicleWithHighPrice.sumOfPrices",
                                               "TgEntityWithManyPropTypes.simplyMoneyWithTaxAndExTaxAmountTypeProp.exTaxAmount")));
    }

    @Test
    public void all_numeric_parts_of_money_that_queries_can_use_are_offered() {
        final var support = new Support(TgEntityWithManyPropTypes.class);
        final var props = querySourceInfoProvider().getDeclaredQuerySourceInfo(TgEntityWithManyPropTypes.class).getProps();
        final var moneyProps = Finder.streamProperties(TgEntityWithManyPropTypes.class).filter(field -> field.getType() == Money.class).map(Field::getName).toList();
        assertTrue(moneyProps.size() > 1);
        for (final var name : moneyProps) {
            final var parts = new HashSet<>(((QuerySourceItemForComponentType<?>) props.get(name)).getSubitems().keySet());
            parts.remove("currency");
            assertEquals(name, parts, offered(support, name + ".").map(text -> text.substring(name.length() + 1)).collect(toSet()));
        }
    }

    private static List<Class<? extends AbstractEntity<?>>> persistentAndSyntheticTypes() {
        final var types = PlatformTestDomainTypes.entityTypes.stream()
                .filter(type -> metadata().forEntityOpt(type).filter(em -> em.isPersistent() || em.isSynthetic()).isPresent())
                .toList();
        assertTrue(types.containsAll(List.of(TgVehicle.class, TgReVehicleModel.class)));
        return (List) types;
    }

    /// Returns what is offered at the first two levels, and names that may be accepted even though they are not offered.
    ///
    private static Set<String> names(final Support support) {
        final var names = new TreeSet<>(Set.of("KEY", "id", "version"));
        offered(support, "").forEach(name -> {
            names.add(name);
            offered(support, name + ".").forEach(names::add);
        });
        Finder.streamProperties(support.type).map(Field::getName).forEach(name -> {
            names.add(name);
            Stream.of("key", "desc", "KEY", "id", "amount", "taxAmount", "exTaxAmount", "taxPercent", "zero").forEach(part -> names.add("%s.%s".formatted(name, part)));
        });
        return names;
    }

    private static Stream<String> offered(final Support support, final String typed) {
        return support.complete(null, "expression", typed, typed.length()).stream()
                .filter(completion -> completion.kind().equals(PROPERTY_KIND))
                .map(DslCompletion::text);
    }

    private static boolean canBeQueried(final Class<? extends AbstractEntity<?>> type, final String name) {
        try {
            final var model = new ExpressionText2ModelConverter(type, name).convert().getModel();
            final var query = select((Class<TgVehicle>) (Class<?>) type).yield().expr(model).as("result").modelAsAggregate();
            eqlQueryTransformer().getModelResult(new QueryProcessingModel<>(query, null, null, Map.of(), false), Optional.empty());
            return true;
        } catch (final EqlException ex) {
            return false;
        } catch (final Exception ex) {
            throw new AssertionError("%s.%s".formatted(type.getSimpleName(), name), ex);
        }
    }

    private static class Support extends AbstractExpressionSupport<AbstractEntity<?>> {
        private final Class<? extends AbstractEntity<?>> type;

        Support(final Class<? extends AbstractEntity<?>> type) {
            this.type = type;
        }

        @Override
        protected Optional<Class<? extends AbstractEntity<?>>> contextType(final AbstractEntity<?> entity, final CharSequence property) {
            return Optional.of(type);
        }
    }

}
