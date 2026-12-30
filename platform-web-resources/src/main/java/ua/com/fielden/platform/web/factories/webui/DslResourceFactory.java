package ua.com.fielden.platform.web.factories.webui;

import com.google.inject.Injector;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.Restlet;
import org.restlet.data.Method;
import org.restlet.data.Reference;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.webui.DslResource;

/// A factory for [DslResource], which supports editors for text in domain-specific languages.
///
public class DslResourceFactory extends Restlet {

    /// The URI template of the resource, where the operation is either [DslResource#ANALYSIS] or [DslResource#COMPLETION].
    ///
    public static final String BINDING_PATH = "/dsl/{entityType}/{property}/{operation}";

    private final IWebUiConfig webUiConfig;
    private final Injector injector;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;
    private final ICompanionObjectFinder companionFinder;
    private final RestServerUtil restUtil;
    private final IDeviceProvider deviceProvider;
    private final IDates dates;

    public DslResourceFactory(final IWebUiConfig webUiConfig, final Injector injector) {
        this.webUiConfig = webUiConfig;
        this.injector = injector;
        this.authorisationModel = injector.getInstance(IAuthorisationModel.class);
        this.securityTokenProvider = injector.getInstance(ISecurityTokenProvider.class);
        this.companionFinder = injector.getInstance(ICompanionObjectFinder.class);
        this.restUtil = injector.getInstance(RestServerUtil.class);
        this.deviceProvider = injector.getInstance(IDeviceProvider.class);
        this.dates = injector.getInstance(IDates.class);
    }

    @Override
    public void handle(final Request request, final Response response) {
        super.handle(request, response);

        if (Method.POST == request.getMethod()) {
            new DslResource(
                    attribute(request, "entityType"),
                    attribute(request, "property"),
                    attribute(request, "operation"),
                    webUiConfig,
                    injector::getInstance,
                    authorisationModel,
                    securityTokenProvider,
                    companionFinder,
                    restUtil,
                    deviceProvider,
                    dates,
                    getContext(),
                    request,
                    response
            ).handle();
        }
    }

    private static String attribute(final Request request, final String name) {
        return Reference.decode((String) request.getAttributes().get(name));
    }

}
