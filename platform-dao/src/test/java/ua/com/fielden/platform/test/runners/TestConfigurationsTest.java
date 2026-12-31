package ua.com.fielden.platform.test.runners;

import org.junit.Test;
import org.junit.runner.JUnitCore;
import org.junit.runner.RunWith;
import org.junit.runner.Runner;
import ua.com.fielden.platform.persistence.types.SecurityTokenType;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.test_config.H2OrPostgreSqlOrSqlServerContextSelector;
import ua.com.fielden.platform.test_config.SsoAuthModeContextSelector;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;

/// Tests for test cases with different configurations that run in the same JVM, see [AbstractDomainDrivenTestCaseRunner].
///
public class TestConfigurationsTest {

    /// All runners are created first, which creates the configurations, and so static dependencies belong to one of them.
    /// Whichever it is, one of the test cases would fail if they were not assigned again.
    ///
    @Test
    public void static_dependencies_belong_to_the_configuration_that_a_test_case_runs_with() throws Exception {
        final var defaultRunner = new H2OrPostgreSqlOrSqlServerContextSelector(DefaultTestCase.class);
        final var ssoRunner = new SsoAuthModeContextSelector(SsoTestCase.class);

        assertPasses(defaultRunner);
        assertPasses(ssoRunner);
        assertPasses(defaultRunner);
    }

    private static void assertPasses(final Runner runner) {
        final var result = new JUnitCore().run(runner);
        assertThat(result.getFailures()).isEmpty();
        assertThat(result.getRunCount()).isEqualTo(1);
    }

    /// Security tokens are read from the database with a token provider that is injected statically.
    /// Tokens for the items of the main menu are known only to the provider that they are registered with.
    ///
    public static abstract class SecurityTokenTestCase extends AbstractDaoTestCase {

        @Test
        public void security_tokens_are_found_with_the_token_provider_of_the_test_case() {
            final var provider = getInstance(ISecurityTokenProvider.class);
            provider.registerMainMenuItemTokens(List.of(new MainMenuItemTokenSpec(getClass(), "Item", Optional.empty())));
            final var token = provider.getTokenByName(MAIN_MENU_ITEM_ACCESS.forClassName().formatted(getClass().getSimpleName())).orElseThrow();

            assertThat(SecurityTokenType.INSTANCE.instantiate(token.getName(), null)).isEqualTo(token);
        }

    }

    @RunWith(H2OrPostgreSqlOrSqlServerContextSelector.class)
    public static class DefaultTestCase extends SecurityTokenTestCase {}

    @RunWith(SsoAuthModeContextSelector.class)
    public static class SsoTestCase extends SecurityTokenTestCase {}

}
