package ua.com.fielden.platform.web.centre;

import org.junit.Test;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.web.centre.api.EntityCentreConfig;

import java.util.List;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static ua.com.fielden.platform.web.centre.HomeSummary.homeSummaries;
import static ua.com.fielden.platform.web.centre.api.impl.EntityCentreBuilder.centreFor;

/// Tests which summaries of an entity centre are shown on its Home card, and how they are labelled.
///
public class HomeSummaryTest {

    @Test
    public void centre_without_summaries_has_none_for_Home() {
        final var config = centreFor(TgVehicle.class).addProp("this").also().addProp("price").build();

        assertEquals(List.of(), homeSummaries(config, TgVehicle.class, prop -> true));
    }

    @Test
    public void first_three_summaries_in_the_order_of_declaration_are_shown_if_none_is_marked() {
        final var config = centreFor(TgVehicle.class)
                .addProp("this").withSummary("total_count", "COUNT(SELF)", "Count:The number of matching vehicles.")
                .also().addProp("price").withSummary("max_price", "MAX(price)", "Max:Max price.").withSummary("min_price", "MIN(price)", "Min:Min price.")
                .also().addProp("purchasePrice").withSummary("sum_purchase_price", "SUM(purchasePrice)", "Sum:Sum of purchase prices.")
                .build();

        assertEquals(List.of("total_count", "max_price", "min_price"), aliases(homeSummaries(config, TgVehicle.class, prop -> true)));
    }

    @Test
    public void only_marked_summaries_are_shown_if_any_is_marked() {
        final var config = centreFor(TgVehicle.class)
                .addProp("this").withSummary("total_count", "COUNT(SELF)", "Count:The number of matching vehicles.").showOnHome()
                .also().addProp("price").withSummary("max_price", "MAX(price)", "Max:Max price.").withSummary("min_price", "MIN(price)", "Min:Min price.").showOnHome()
                .also().addProp("purchasePrice").withSummary("sum_purchase_price", "SUM(purchasePrice)", "Sum:Sum of purchase prices.", 18, 2).showOnHome()
                                                .withSummary("avg_purchase_price", "AVG(purchasePrice)", "Avg:Average purchase price.").showOnHome()
                .build();

        // There are more of them than would be shown without marks.
        assertEquals(List.of("total_count", "min_price", "sum_purchase_price", "avg_purchase_price"), aliases(homeSummaries(config, TgVehicle.class, prop -> true)));
    }

    @Test
    public void mark_retains_the_definition_of_the_summary() {
        final var summary = centreFor(TgVehicle.class)
                .addProp("price").withSummary("sum_price", "SUM(price)", "Sum:Sum of prices.", 20, 4).showOnHome()
                .build()
                .getSummaryExpressions().get("price").getFirst();

        assertTrue(summary.markedForHome);
        assertEquals(List.of("sum_price", "SUM(price)", "Sum", "Sum of prices.", 20, 4),
                     List.of(summary.alias, summary.expression, summary.title, summary.desc, summary.precision, summary.scale));
    }

    @Test
    public void summaries_of_inaccessible_columns_are_not_shown_and_do_not_affect_the_choice_of_others() {
        final var config = centreFor(TgVehicle.class)
                .addProp("this").withSummary("total_count", "COUNT(SELF)", "Count:The number of matching vehicles.")
                .also().addProp("price").withSummary("max_price", "MAX(price)", "Max:Max price.").showOnHome()
                .also().addProp("purchasePrice").withSummary("sum_purchase_price", "SUM(purchasePrice)", "Sum:Sum of purchase prices.")
                .build();

        assertEquals(List.of("total_count", "sum_purchase_price"), aliases(homeSummaries(config, TgVehicle.class, prop -> !"price".equals(prop))));
        assertEquals(List.of("max_price"), aliases(homeSummaries(config, TgVehicle.class, prop -> !prop.isEmpty())));
    }

    @Test
    public void summary_is_labelled_with_the_titles_of_its_column_and_its_own() {
        assertEquals(new HomeSummary("sum_", Optional.of("Purchase Price"), "Sum", Optional.of("Sum of purchase prices.")),
                     theOnlySummary(centreFor(TgVehicle.class).addProp("purchasePrice").withSummary("sum_", "SUM(purchasePrice)", "Sum: Sum of purchase prices.").build()));
    }

    @Test
    public void count_of_all_records_is_labelled_with_its_own_title_alone_whichever_column_it_is_declared_for() {
        assertEquals(new HomeSummary("count_", Optional.empty(), "Count", Optional.of("The number of vehicles.")),
                     theOnlySummary(centreFor(TgVehicle.class).addProp("this").withSummary("count_", "COUNT(SELF)", "Count:The number of vehicles.").build()));
        assertEquals(new HomeSummary("count_", Optional.empty(), "Count", Optional.empty()),
                     theOnlySummary(centreFor(TgVehicle.class).addProp("price").withSummary("count_", "count( self )", "Count").build()));
        // Number of distinct values of a column is not the number of all records.
        assertTrue(theOnlySummary(centreFor(TgVehicle.class).addProp("price").withSummary("count_", "COUNT(price)", "Count").build()).maybeColumnTitle().isPresent());
    }

    @Test
    public void summary_whose_title_names_its_column_is_labelled_with_its_own_title_alone() {
        assertEquals(new HomeSummary("sum_", Optional.empty(), "Total purchase price", Optional.of("Sum.")),
                     theOnlySummary(centreFor(TgVehicle.class).addProp("purchasePrice").withSummary("sum_", "SUM(purchasePrice)", "Total purchase price:Sum.").build()));
    }

    private static HomeSummary theOnlySummary(final EntityCentreConfig<TgVehicle> config) {
        final var summaries = homeSummaries(config, TgVehicle.class, prop -> true);
        assertEquals(1, summaries.size());
        return summaries.getFirst();
    }

    private static List<String> aliases(final List<HomeSummary> summaries) {
        return summaries.stream().map(HomeSummary::alias).toList();
    }

}
