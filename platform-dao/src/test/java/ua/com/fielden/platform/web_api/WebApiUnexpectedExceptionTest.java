package ua.com.fielden.platform.web_api;

import org.junit.Test;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.AbstractAuthorisationModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ua.com.fielden.platform.web_api.GraphQLService.DEFAULT_MAX_PAGE_CAPACITY;
import static ua.com.fielden.platform.web_api.GraphQLService.DEFAULT_MAX_QUERY_DEPTH;
import static ua.com.fielden.platform.web_api.WebApiUtils.input;

/// Test for exceptions that occur in the GraphQL Web API outside of data fetching, and are not errors in the query.
///
public class WebApiUnexpectedExceptionTest extends AbstractDaoTestCase {

    @Test
    public void an_exception_that_is_not_an_error_in_the_query_is_thrown_to_the_caller() {
        final var exception = new IllegalStateException("Authorisation is unavailable.");
        // Field visibility depends on the authorisation model, and is determined when a query is validated.
        final var webApi = new GraphQLService(
                DEFAULT_MAX_QUERY_DEPTH,
                DEFAULT_MAX_PAGE_CAPACITY,
                getInstance(IApplicationDomainProvider.class),
                getInstance(ICompanionObjectFinder.class),
                new AbstractAuthorisationModel() {
                    @Override
                    public Result authorise(final Class<? extends ISecurityToken> token) {
                        throw exception;
                    }
                },
                getInstance(ISecurityTokenProvider.class),
                getInstance(EntityTypeIntrospection.class),
                getInstance(EntityAggregation.class),
                getInstance(FluentConditions.class),
                getInstance(GraphQLCommon.class));

        assertThatThrownBy(() -> webApi.execute(input("{tgWebApiEntity{key}}"))).isSameAs(exception);
    }

}
