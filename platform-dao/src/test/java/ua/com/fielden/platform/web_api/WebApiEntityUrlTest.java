package ua.com.fielden.platform.web_api;

import org.junit.Test;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.eql.meta.QuerySourceInfoProvider;
import ua.com.fielden.platform.sample.domain.TgAuthor;
import ua.com.fielden.platform.sample.domain.TgAuthorship;
import ua.com.fielden.platform.sample.domain.TgPersonName;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.web.interfaces.IEntityMasterUrlProvider;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.web_api.EntityAggregationValidator.ERR_NON_PROPERTY_IN_AGGREGATION;
import static ua.com.fielden.platform.web_api.GraphQLCommon.URL_FIELD_NAME;
import static ua.com.fielden.platform.web_api.WebApiUtils.*;

/// Test for field `_url` of entity types in the GraphQL Web API, which yields the URL of the entity master for an entity.
///
public class WebApiEntityUrlTest extends AbstractDaoTestCase {

    /// Treats [TgPersonName] as having no entity master, and yields a URL that contains the entity's `id` for every other entity.
    ///
    private static final IEntityMasterUrlProvider URL_PROVIDER = entity -> entity instanceof TgPersonName
            ? Optional.empty()
            : Optional.of(url(entity.getId()));

    private final IWebApi webApi = new GraphQLService(
            getInstance(IApplicationDomainProvider.class),
            getInstance(QuerySourceInfoProvider.class),
            getInstance(ICompanionObjectFinder.class),
            getInstance(IAuthorisationModel.class),
            getInstance(ISecurityTokenProvider.class),
            getInstance(EntityTypeIntrospection.class),
            getInstance(EntityAggregation.class),
            getInstance(FluentConditions.class),
            getInstance(GraphQLCommon.class),
            URL_PROVIDER);

    // : Data queries

    @Test
    public void url_of_an_entity_is_the_url_of_its_entity_master() {
        assertThat(rowsOf("{tgAuthor{id _url}}", "tgAuthor"))
                .isNotEmpty()
                .allSatisfy(row -> assertThat(row.get(URL_FIELD_NAME)).isEqualTo(url(row.get("id"))));

        assertThat(rowsOf("{tgAuthorship{author{id _url}}}", "tgAuthorship"))
                .isNotEmpty()
                .allSatisfy(row -> {
                    final var author = (Map<String, Object>) row.get("author");
                    assertThat(author.get(URL_FIELD_NAME)).isEqualTo(url(author.get("id")));
                });
    }

    /// This test does not actually cover the logic that tests whether an entity has a master,
    /// as this whole test class uses a mock [IEntityMasterUrlProvider] rather than the standard implementation, which is defined in the Web UI module.
    ///
    @Test
    public void url_is_null_for_an_entity_without_an_entity_master() {
        final var rows = rowsOf("{tgAuthor{name{id _url}}}", "tgAuthor");

        assertThat(rows).isNotEmpty().allSatisfy(row -> {
            final var name = (Map<String, Object>) row.get("name");
            assertThat(name.get("id")).as("A person name is expected to have an id, so that only the lack of an entity master accounts for the result.").isNotNull();
            assertThat(name).containsEntry(URL_FIELD_NAME, null);
        });
    }

    @Test
    public void url_is_null_for_an_entity_without_id() {
        final var rows = rowsOf("{tgPublishedYearly{id qty _url}}", "tgPublishedYearly");

        assertThat(rows).isNotEmpty().allSatisfy(row -> {
            assertThat(row.get("id")).as("Instances of TgPublishedYearly are expected to have no id.").isNull();
            assertThat(row).containsEntry(URL_FIELD_NAME, null);
        });
    }

    // : Schema

    @Test
    public void an_entity_type_has_url_and_a_union_type_does_not() {
        assertThat(schemaFieldsOf("TgAuthor")).contains(URL_FIELD_NAME);
        assertThat(schemaFieldsOf("TgUnion")).as("A union type exposes only its members.").isNotEmpty().doesNotContain(URL_FIELD_NAME);
    }

    // : Aggregation queries

    @Test
    public void url_cannot_be_selected_in_an_aggregation_query() {
        assertThat(errorsOf("{tgAuthor_agg{groupBy{_url}}}")).anySatisfy(err -> assertThat(err.toString()).contains(ERR_NON_PROPERTY_IN_AGGREGATION.formatted("groupBy._url")));
        assertThat(errorsOf("{tgAuthorship_agg{groupBy{author{_url}}}}")).anySatisfy(err -> assertThat(err.toString()).contains(ERR_NON_PROPERTY_IN_AGGREGATION.formatted("groupBy.author._url")));
    }

    // : Conditions and the meta-schema

    @Test
    public void conditions_cannot_refer_to_url() {
        assertThat(errorsOf("{tgAuthor(where: {cond: {_url: {eq: \"%s\"}}}){key}}".formatted(url(1))))
                .anySatisfy(err -> assertThat(err.toString()).contains("'TgAuthor_Cond_cond': '_url'"));
    }

    @Test
    public void url_is_not_described_as_a_property_by_the_meta_schema() {
        final var types = rowsOf("{_entityType(eq: \"TgAuthor\"){properties{name}}}", "_entityType");
        assertThat(types).hasSize(1);

        final var names = ((List<Map<String, Object>>) types.getFirst().get("properties")).stream().map(prop -> prop.get("name")).toList();
        assertThat(names).isNotEmpty().doesNotContain(URL_FIELD_NAME);
    }

    // : Utilities

    private static String url(final Object id) {
        return "https://tg.test/#/master/" + id;
    }

    /// Returns the rows of `rootField`, asserting that the query produced no errors.
    ///
    private List<Map<String, Object>> rowsOf(final String query, final String rootField) {
        final var result = webApi.execute(input(query));
        assertThat(errors(result)).as("Errors for [%s].".formatted(query)).isEmpty();
        return (List<Map<String, Object>>) data(result).get(rootField);
    }

    /// Returns the names of the fields that the schema declares for `typeName`.
    ///
    private List<String> schemaFieldsOf(final String typeName) {
        final var type = (Map<String, Object>) data(webApi.execute(input("{__type(name:\"%s\"){fields{name}}}".formatted(typeName)))).get("__type");
        assertThat(type).as("Type [%s] is not present in the schema.".formatted(typeName)).isNotNull();
        return ((List<Map<String, Object>>) type.get("fields")).stream().map(field -> (String) field.get("name")).toList();
    }

    private List<Object> errorsOf(final String query) {
        return errors(webApi.execute(input(query)));
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        if (useSavedDataPopulationScript()) {
            return;
        }

        final var john = save(new_(TgPersonName.class, "JOHN"));
        final var smith = save(new_composite(TgAuthor.class, john, "SMITH", null));
        save(new_composite(TgAuthorship.class, smith, "First Book"));
    }

}
