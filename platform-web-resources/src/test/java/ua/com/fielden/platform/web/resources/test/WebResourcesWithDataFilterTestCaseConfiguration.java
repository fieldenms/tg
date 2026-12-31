package ua.com.fielden.platform.web.resources.test;

import ua.com.fielden.platform.entity.query.IFilter;
import ua.com.fielden.platform.test.IDomainDrivenTestCaseConfiguration;

import java.util.Properties;

/// The configuration of [WebResourcesTestCaseConfiguration] with [WebResourcesTestDataFilter] bound as the data filter, [IFilter].
/// It is used by [WebResourcesWithDataFilterTestRunner].
///
public final class WebResourcesWithDataFilterTestCaseConfiguration implements IDomainDrivenTestCaseConfiguration {

    private final WebResourcesTestCaseConfiguration configuration;

    public WebResourcesWithDataFilterTestCaseConfiguration(final Properties properties) {
        configuration = new WebResourcesTestCaseConfiguration(
            properties,
            binder -> binder.bind(IFilter.class).to(WebResourcesTestDataFilter.class)
        );
    }

    @Override
    public <T> T getInstance(final Class<T> type) {
        return configuration.getInstance(type);
    }

}
