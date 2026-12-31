package ua.com.fielden.platform.web.resources.webui;

import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Status;
import org.restlet.representation.Representation;
import org.restlet.resource.Get;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.Template;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebResourceLoader;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;

import java.util.Optional;

import static org.restlet.data.MediaType.TEXT_HTML;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;
import static ua.com.fielden.platform.security.tokens.TokenUtils.findToken;
import static ua.com.fielden.platform.web.factories.webui.ResourceFactoryUtils.getCustomView;
import static ua.com.fielden.platform.web.resources.webui.FileResource.createRepresentation;
import static ua.com.fielden.platform.web.utils.WebUiResourceUtils.handleUndesiredExceptions;

/// Represents a web server resource that returns a custom view component for the specified view name.
///
/// Loading a custom view in the main menu is subject to authorisation by the access token of its menu item (see [Template#MAIN_MENU_ITEM_ACCESS]).
/// The resource responds with status 403 if it is not authorised.
/// A custom view that is not in the main menu has no access token and is loaded without authorisation.
///
public class CustomViewResource extends AbstractWebResource {
    private final String viewName;
    private final IWebUiConfig webUiConfig;
    private final IWebResourceLoader webResourceLoader;
    private final RestServerUtil restUtil;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;

    public CustomViewResource(
            final IWebUiConfig webUiConfig,
            final IWebResourceLoader webResourceLoader,
            final RestServerUtil restUtil,
            final IAuthorisationModel authorisationModel,
            final ISecurityTokenProvider securityTokenProvider,
            final IDeviceProvider deviceProvider,
            final IDates dates,
            final Context context,
            final Request request,
            final Response response
    ) {
        super(context, request, response, deviceProvider, dates);
        this.viewName = (String) request.getAttributes().get("viewName");
        this.webUiConfig = webUiConfig;
        this.webResourceLoader = webResourceLoader;
        this.restUtil = restUtil;
        this.authorisationModel = authorisationModel;
        this.securityTokenProvider = securityTokenProvider;
    }

    @Get
    @Override
    public Representation get() {
        return handleUndesiredExceptions(getResponse(), () -> {
            final var authorisationResult = authoriseLoading();
            if (!authorisationResult.isSuccessful()) {
                getResponse().setStatus(Status.CLIENT_ERROR_FORBIDDEN);
                return restUtil.errorJSONRepresentation(authorisationResult);
            }
            return createRepresentation(webResourceLoader, TEXT_HTML, "/custom_view/" + this.viewName, getReference().getRemainingPart());
        }, restUtil);
    }

    private Result authoriseLoading() {
        return Optional.ofNullable(getCustomView(viewName, webUiConfig))
                .flatMap(view -> findToken(view.getClass().getSimpleName(), MAIN_MENU_ITEM_ACCESS, securityTokenProvider))
                .map(authorisationModel::authorise)
                .orElseGet(Result::successful);
    }

}
