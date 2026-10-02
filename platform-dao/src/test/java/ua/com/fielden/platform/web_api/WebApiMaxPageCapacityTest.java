package ua.com.fielden.platform.web_api;

import org.junit.Test;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.sample.domain.TgWebApiEntity;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.web_api.exceptions.WebApiException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.web_api.FieldSchema.DEFAULT_PAGE_CAPACITY;
import static ua.com.fielden.platform.web_api.GraphQLService.DEFAULT_MAX_QUERY_DEPTH;
import static ua.com.fielden.platform.web_api.GraphQLService.ERR_INVALID_MAX_PAGE_CAPACITY;
import static ua.com.fielden.platform.web_api.RootEntityFetcher.ERR_PAGE_CAPACITY_TOO_LARGE;
import static ua.com.fielden.platform.web_api.WebApiUtils.data;
import static ua.com.fielden.platform.web_api.WebApiUtils.errors;
import static ua.com.fielden.platform.web_api.WebApiUtils.input;

/// Test for the GraphQL Web API maximum page capacity, configured via the `web.api.maxPageCapacity` application property.
///
public class WebApiMaxPageCapacityTest extends AbstractDaoTestCase {

    /// A query nested to depth 3 (`tgWebApiEntity` -> `model` -> `make`), with `__typename` as the leaf.
    /// This is the same nesting exercised by [WebApiIntrospectionTest], so the shape is known to be valid.
    private static final String DEEP_QUERY = "{tgWebApiEntity{model{make{__typename}}}}";

    /// Creates a Web API service ([GraphQLService]) with an explicit maximum page capacity, reusing the injected collaborators.
    ///
    private IWebApi webApi(final int maxPageCapacity) {
        return new GraphQLService(
                DEFAULT_MAX_QUERY_DEPTH,
                maxPageCapacity,
                getInstance(IApplicationDomainProvider.class),
                getInstance(ICompanionObjectFinder.class),
                getInstance(IAuthorisationModel.class),
                getInstance(ISecurityTokenProvider.class),
                getInstance(EntityTypeIntrospection.class),
                getInstance(EntityAggregation.class),
                getInstance(FluentConditions.class));
    }

    @Test
    public void query_within_maximum_page_capacity_executes_successfully() {
        final var result = webApi(10).execute(input("{tgWebApiEntity(pageCapacity:10) {key}}"));
        assertThat(errors(result)).isEmpty();
    }

    @Test
    public void query_exceeding_maximum_page_capacity_includes_an_error() {
        final var result = webApi(10).execute(input("{tgWebApiEntity(pageCapacity:11) {key}}"));
        assertThat(errors(result)).isNotEmpty();
        assertThat(errors(result)).anySatisfy(err -> assertThat(err.toString()).contains(ERR_PAGE_CAPACITY_TOO_LARGE.formatted(11, 10)));
    }

    @Test
    public void query_exceeding_maximum_page_capacity_returns_a_page_of_the_maximum_capacity() {
        final var maxPageCapacity = 2;
        createEntities("A", "B", "C", "D", "E");

        final var firstPage = webApi(maxPageCapacity).execute(input("{tgWebApiEntity(pageCapacity:3) {key}}"));
        assertThat(keys(firstPage)).containsExactly("A", "B");

        final var secondPage = webApi(maxPageCapacity).execute(input("{tgWebApiEntity(pageCapacity:3, pageNumber:1) {key}}"));
        assertThat(keys(secondPage)).containsExactly("C", "D");
    }

    @Test
    public void maximum_page_capacity_below_the_default_replaces_the_default_without_an_error() {
        final var maxPageCapacity = 2;
        assertThat(maxPageCapacity).isLessThan(DEFAULT_PAGE_CAPACITY);
        createEntities("A", "B", "C");

        for (final var query : List.of("{tgWebApiEntity {key}}",
                                       "{tgWebApiEntity(pageCapacity:null) {key}}",
                                       "{tgWebApiEntity(pageCapacity:0) {key}}")) {
            final var result = webApi(maxPageCapacity).execute(input(query));
            assertThat(errors(result)).as("Errors for [%s].", query).isEmpty();
            assertThat(keys(result)).as("Keys for [%s].", query).containsExactly("A", "B");
        }
    }

    @Test
    public void maximum_page_capacity_must_be_positive() {
        assertThatThrownBy(() -> webApi(0))
                .isInstanceOf(WebApiException.class)
                .hasMessage(ERR_INVALID_MAX_PAGE_CAPACITY);
        assertThatCode(() -> webApi(1)).doesNotThrowAnyException();
    }

    private void createEntities(final String... keys) {
        for (final var key : keys) {
            save(new_(TgWebApiEntity.class, key));
        }
        assertThat(co(TgWebApiEntity.class).count(select(TgWebApiEntity.class).model()))
                .as("Number of entities, all of which are expected to be created here.")
                .isEqualTo(keys.length);
    }

    /// The keys of the entities returned by root field `tgWebApiEntity`, in the order of the result.
    ///
    @SuppressWarnings("unchecked")
    private static List<Object> keys(final Map<String, Object> result) {
        return ((List<Map<String, Object>>) data(result).get("tgWebApiEntity")).stream()
                .map(entity -> entity.get(KEY))
                .toList();
    }

}
