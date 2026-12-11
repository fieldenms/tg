package ua.com.fielden.platform.web.resources.webui;

import org.junit.Test;
import ua.com.fielden.platform.web.resources.webui.exceptions.InvalidUiConfigException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static ua.com.fielden.platform.web.resources.webui.AbstractWebUiConfig.ERR_APP_VERSION_LINE_BREAK;
import static ua.com.fielden.platform.web.resources.webui.AbstractWebUiConfig.appVersionAnnouncement;

/// Tests for the application version announcement, composed by [AbstractWebUiConfig] for SSE clients.
///
public class AppVersionAnnouncementTest {

    private static final String VERSION = "Application (2026-12-11)", DEPLOYMENT_ID = "Application (2026-12-11)|abc1234";

    @Test
    public void announcement_puts_the_version_and_the_deployment_id_on_separate_lines() {
        assertEquals(VERSION + "\n" + DEPLOYMENT_ID, appVersionAnnouncement(VERSION, DEPLOYMENT_ID));
    }

    @Test
    public void version_with_a_line_feed_is_rejected() {
        final var version = "Application\n(2026-12-11)";

        final var ex = assertThrows(InvalidUiConfigException.class, () -> appVersionAnnouncement(version, DEPLOYMENT_ID));

        assertEquals(ERR_APP_VERSION_LINE_BREAK.formatted(version, DEPLOYMENT_ID), ex.getMessage());
    }

    @Test
    public void deployment_id_with_a_carriage_return_is_rejected() {
        final var deploymentId = "Application (2026-12-11)\r|abc1234";

        final var ex = assertThrows(InvalidUiConfigException.class, () -> appVersionAnnouncement(VERSION, deploymentId));

        assertEquals(ERR_APP_VERSION_LINE_BREAK.formatted(VERSION, deploymentId), ex.getMessage());
    }

}
