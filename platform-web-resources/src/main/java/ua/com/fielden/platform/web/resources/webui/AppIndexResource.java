package ua.com.fielden.platform.web.resources.webui;

import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.representation.Representation;
import org.restlet.resource.Get;
import ua.com.fielden.platform.basic.config.Workflows;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebResourceLoader;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;

import java.io.ByteArrayInputStream;
import java.lang.management.ManagementFactory;

import static java.lang.String.join;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.restlet.data.MediaType.TEXT_HTML;
import static org.restlet.data.MediaType.TEXT_URI_LIST;
import static ua.com.fielden.platform.web.resources.RestServerUtil.encodedRepresentation;
import static ua.com.fielden.platform.web.resources.webui.FileResource.createRepresentation;

/**
 * Responds to GET request with a generated application specific index resource (for desktop and mobile web apps).
 * <p>
 * The returned HTML should be thought of as <code>index.html</code> in its classical meaning.
 *
 * @author TG Team
 *
 */
public class AppIndexResource extends AbstractWebResource {
    public static final String BINDING_PATH = "/";
    public static final String FILE_APP_INDEX_HTML = "/app/tg-app-index.html";

    /// Suffix for the Service Worker request that asks for the paths of all deployment resources.
    /// Requests with this suffix must never be redirected to the login resource by `AbstractWebResourceGuard`.
    /// Otherwise, a login page would be taken for the list of deployment resources, making every cached resource look redundant.
    ///
    public static final String RESOURCES_URL_SUFFIX = "?resources=true";

    private static final String RESOURCES_DELIMITER = "\n";

    private final IWebUiConfig webUiConfig;
    private final IUserProvider userProvider;
    private final IWebResourceLoader webResourceLoader;

    /**
     * Creates {@link AppIndexResource} instance.
     *
     * @param context
     * @param request
     * @param response
     */
    public AppIndexResource(
            final IWebResourceLoader webResourceLoader,
            final IWebUiConfig webUiConfig,
            final IUserProvider userProvider,
            final IDeviceProvider deviceProvider,
            final IDates dates,
            final Context context,
            final Request request, 
            final Response response) {
        super(context, request, response, deviceProvider, dates);
        this.webUiConfig = webUiConfig;
        this.userProvider = userProvider;
        this.webResourceLoader = webResourceLoader;
    }

    @Get
    @Override
    public Representation get() {
        final User currentUser = userProvider.getUser();
        if (!Workflows.deployment.equals(webUiConfig.workflow()) && !Workflows.vulcanizing.equals(webUiConfig.workflow()) && isDebugMode() && currentUser != null) {
            // if application user hits refresh -- all configurations will be cleared. This is useful when using with JRebel / Eclipse Debug -- no need to restart server after 
            //  changing Web UI configurations (all configurations should exist in scope of IWebUiConfig.initConfiguration() method).
            webUiConfig.clearConfiguration();
            webUiConfig.initConfiguration();
            webUiConfig.registerMainMenuItemTokens();
        }
        // Handle special Service Worker '?resources=true' GET request against `AppIndexResource` (aka '/').
        if (getReference().getRemainingPart().endsWith(RESOURCES_URL_SUFFIX)) {
            return encodedRepresentation(new ByteArrayInputStream(join(RESOURCES_DELIMITER, webResourceLoader.deploymentResourcePaths()).getBytes(UTF_8)), TEXT_URI_LIST);
        }
        // Handle actual `AppIndexResource` generated file (see 'index.html').
        return createRepresentation(webResourceLoader, TEXT_HTML, FILE_APP_INDEX_HTML, getReference().getRemainingPart());
    }

    /**
     * Indicates whether JRebel was enabled in this instance of server JVM by using OS-specific '-agentpath:' VM argument (this is the preferred way to enable JRebel for java applications).
     * 
     * @return
     */
    private boolean isDebugMode() {
        return ManagementFactory.getRuntimeMXBean()
                .getInputArguments().toString().indexOf("jdwp") >= 0;
    }
}
