package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Injector;
import ua.com.fielden.platform.basic.config.Workflows;

/// A web UI configuration without centres, masters and a menu, for tests that configure only what they need.
///
class EmptyWebUiConfig extends AbstractWebUiConfig {

    EmptyWebUiConfig(final Injector injector) {
        super("Test", Workflows.development, new String[0]);
        setInjector(injector);
    }

    @Override
    public String getDomainName() {
        return "tgdev.com";
    }

    @Override
    public String getPath() {
        return "/";
    }

    @Override
    public int getPort() {
        return 80;
    }

}
