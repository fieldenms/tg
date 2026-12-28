package ua.com.fielden.platform.web_api;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import ua.com.fielden.platform.entity.query.IFilter;
import ua.com.fielden.platform.sample.domain.TgVehicleMake;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.sample.domain.TgWebApiEntity;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.resources.test.WebResourcesTestDataFilter;
import ua.com.fielden.platform.web.resources.test.WebResourcesWithDataFilterTestRunner;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.web.resources.test.WebResourcesTestDataFilter.HIDDEN_KEY;
import static ua.com.fielden.platform.web_api.WebApiUtils.*;

/// Test for user data filtering in data and aggregation queries:
/// a root field queries only those entities that satisfy the condition of the data filter, [IFilter].
///
/// The data filter is [WebResourcesTestDataFilter], which hides entities with key `FILTERED`.
///
/// The test data comprises three instances of [TgWebApiEntity]:
///
/// | key      | model    | intProp | hidden |
/// |----------|----------|---------|--------|
/// | VEH1     | 316      | 1       |        |
/// | VEH2     | FILTERED | 2       |        |
/// | FILTERED | A4       | 100     | yes    |
///
/// And three instances of [TgVehicleModel]: 316, A4 and FILTERED, the last of which is hidden.
///
@RunWith(WebResourcesWithDataFilterTestRunner.class)
public class WebApiUserDataFilteringTest extends AbstractWebResourceWithDaoTestCase {

    private static final String WHERE_VEH1_OR_HIDDEN =
            "where: {or: [{cond: {key: {eq: \"VEH1\"}}}, {cond: {key: {eq: \"%s\"}}}]}".formatted(HIDDEN_KEY);

    private final IWebApi webApi = getInstance(IWebApi.class);

    /// A query model is not subject to the data filter by default, so the hidden entities can be found.
    ///
    @Before
    public void assertHiddenEntitiesExist() {
        assertThat(co(TgWebApiEntity.class).count(select(TgWebApiEntity.class).where().prop(KEY).eq().val(HIDDEN_KEY).model())).isEqualTo(1);
        assertThat(co(TgVehicleModel.class).count(select(TgVehicleModel.class).where().prop(KEY).eq().val(HIDDEN_KEY).model())).isEqualTo(1);
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Data queries
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void data_query_returns_only_entities_that_satisfy_the_data_filter() {
        assertThat(query("{ tgWebApiEntity { key } }", "tgWebApiEntity"))
                .containsExactly(Map.of("key", "VEH1"), Map.of("key", "VEH2"));
    }

    @Test
    public void data_query_does_not_return_a_hidden_entity_that_satisfies_where() {
        assertThat(query("{ tgWebApiEntity(%s) { key } }".formatted(WHERE_VEH1_OR_HIDDEN), "tgWebApiEntity"))
                .containsExactly(Map.of("key", "VEH1"));
    }

    @Test
    public void data_query_returns_a_hidden_entity_that_is_reached_through_a_property() {
        assertThat(query("{ tgVehicleModel { key } }", "tgVehicleModel"))
                .containsExactly(Map.of("key", "316"), Map.of("key", "A4"));

        assertThat(query("{ tgWebApiEntity { key model { key } } }", "tgWebApiEntity"))
                .containsExactly(Map.of("key", "VEH1", "model", Map.of("key", "316")),
                                 Map.of("key", "VEH2", "model", Map.of("key", HIDDEN_KEY)));
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Aggregation queries
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void aggregation_query_aggregates_only_entities_that_satisfy_the_data_filter() {
        assertThat(query("{ tgWebApiEntity_agg { count sum { intProp } max { intProp } } }", "tgWebApiEntity_agg"))
                .containsExactly(Map.of("count", 2, "sum", Map.of("intProp", 3), "max", Map.of("intProp", 2)));
    }

    @Test
    public void aggregation_query_does_not_aggregate_a_hidden_entity_that_satisfies_where() {
        assertThat(query("{ tgWebApiEntity_agg(%s) { count } }".formatted(WHERE_VEH1_OR_HIDDEN), "tgWebApiEntity_agg"))
                .containsExactly(Map.of("count", 1));
    }

    @Test
    public void aggregation_query_has_no_group_for_hidden_entities_but_groups_by_a_hidden_entity_that_is_reached_through_a_property() {
        assertThat(query("{ tgWebApiEntity_agg { groupBy { model { key } } count } }", "tgWebApiEntity_agg"))
                .containsExactlyInAnyOrder(Map.of("groupBy", Map.of("model", Map.of("key", "316")), "count", 1),
                                           Map.of("groupBy", Map.of("model", Map.of("key", HIDDEN_KEY)), "count", 1));
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Utilities
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    /// Executes `query`, which must succeed, and returns the value of `rootField`.
    ///
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> query(final String query, final String rootField) {
        final var result = webApi.execute(input(query));
        assertThat(errors(result)).isEmpty();
        return (List<Map<String, Object>>) data(result).get(rootField);
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        final var merc = save(new_(TgVehicleMake.class, "MERC", "Mercedes"));
        final var m316 = save(new_(TgVehicleModel.class, "316", "316").setMake(merc));
        final var a4 = save(new_(TgVehicleModel.class, "A4", "A4").setMake(merc));
        final var hiddenModel = save(new_(TgVehicleModel.class, HIDDEN_KEY, "Hidden model").setMake(merc));

        save(new_(TgWebApiEntity.class, "VEH1").setModel(m316).setIntProp(1));
        save(new_(TgWebApiEntity.class, "VEH2").setModel(hiddenModel).setIntProp(2));
        save(new_(TgWebApiEntity.class, HIDDEN_KEY).setModel(a4).setIntProp(100));
    }

}
