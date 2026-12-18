package ua.com.fielden.platform.web.resources.test;

import org.junit.runner.RunWith;

import java.util.Properties;

/// JUnit test runner for testing of web resources with a data filter.
///
/// Its configuration is that of [WebResourcesTestRunner] with [WebResourcesTestDataFilter] bound as the data filter.
/// The filter hides some test entities from every user.
/// A test class that extends [AbstractWebResourceWithDaoTestCase] uses this runner by annotating it with [RunWith].
///
public class WebResourcesWithDataFilterTestRunner extends WebResourcesTestRunner {

    public WebResourcesWithDataFilterTestRunner(final Class<?> klass) throws Exception {
        super(klass);
    }

    @Override
    protected Properties mkDbProps(final String dbUri) {
        final var props = super.mkDbProps(dbUri);
        props.setProperty("config.domain", WebResourcesWithDataFilterTestCaseConfiguration.class.getName());
        return props;
    }

}
