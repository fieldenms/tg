package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Inject;
import com.google.inject.Injector;
import org.junit.Test;
import ua.com.fielden.platform.basic.config.IApplicationSettings;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.config.IWebUiBuilder;
import ua.com.fielden.platform.web.app.exceptions.WebUiBuilderException;
import ua.com.fielden.platform.web.interfaces.impl.NoOpUserPreferencesProvider;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.util.Optional;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ua.com.fielden.platform.web.app.config.WebUiBuilder.ERR_INVALID_HOME_BACKGROUND_IMAGE;
import static ua.com.fielden.platform.web.resources.webui.ApplicationConfigurationResource.buildConfiguration;

/// A test case for [IWebUiBuilder#withHomeBackground(Optional, Optional, Optional)].
///
public class HomeBackgroundTest extends AbstractWebResourceWithDaoTestCase {

    private static final String IMAGE = "/resources/images/home.svg", COLOUR = "#366A8D", CSS_IMAGE = "top:16px";

    @Inject private Injector injector;
    @Inject private IApplicationSettings appSettings;
    @Inject private IDates dates;

    @Test
    public void the_image_with_its_style_and_the_colour_are_provided_to_a_client() {
        final var config = new EmptyWebUiConfig(injector);
        config.configApp().withHomeBackground(of(IMAGE), of(COLOUR), of(CSS_IMAGE));

        assertBackground(config, IMAGE, COLOUR, CSS_IMAGE);
    }

    @Test
    public void the_image_its_style_and_the_colour_are_optional() {
        final var config = new EmptyWebUiConfig(injector);
        assertBackground(config, "", "", "");

        config.configApp().withHomeBackground(of(IMAGE), empty(), of(CSS_IMAGE));
        assertBackground(config, IMAGE, "", CSS_IMAGE);

        config.configApp().withHomeBackground(empty(), of(COLOUR), empty());
        assertBackground(config, "", COLOUR, "");
    }

    @Test
    public void the_image_must_be_a_web_resource() {
        final var builder = new EmptyWebUiConfig(injector).configApp();

        assertThatThrownBy(() -> builder.withHomeBackground(of("images/home.svg"), of(COLOUR), empty()))
                .isInstanceOf(WebUiBuilderException.class)
                .hasMessage(ERR_INVALID_HOME_BACKGROUND_IMAGE.formatted("images/home.svg", "/resources/"));
    }

    private void assertBackground(final AbstractWebUiConfig config, final String image, final String colour, final String cssImage) {
        assertThat(buildConfiguration(config, appSettings, dates, new NoOpUserPreferencesProvider(), null))
                .containsEntry("homeBackgroundImage", image)
                .containsEntry("homeBackgroundColor", colour)
                .containsEntry("homeBackgroundImageStyle", cssImage);
    }

}
