package ua.com.fielden.platform.web.factories.webui;

import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.name.Names;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.Restlet;
import org.restlet.data.Method;
import ua.com.fielden.platform.criteria.generator.ICriteriaGenerator;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.centre.ICentreConfigSharingModel;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.webui.MenuItemSummaryResource;

import java.time.Duration;

import static ua.com.fielden.platform.ioc.BasicWebServerIocModule.HOME_SUMMARIES_QUERY_TIME_BUDGET_IN_SECONDS;

/// A factory for [MenuItemSummaryResource].
///
/// The simple name of the type that identifies the menu item is a part of the URI, see [#BINDING_PATH].
///
public class MenuItemSummaryResourceFactory extends Restlet {

    private static final String ITEM_TYPE = "itemType";
    public static final String BINDING_PATH = "/menu_item_summary/{%s}".formatted(ITEM_TYPE);

    private final IWebUiConfig webUiConfig;
    private final Duration queryTimeBudget;
    private final RestServerUtil restUtil;
    private final ICompanionObjectFinder companionFinder;
    private final ICriteriaGenerator critGenerator;
    private final EntityFactory entityFactory;
    private final IUserProvider userProvider;
    private final ICentreConfigSharingModel sharingModel;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;
    private final IDeviceProvider deviceProvider;
    private final IDates dates;

    public MenuItemSummaryResourceFactory(final IWebUiConfig webUiConfig, final Injector injector) {
        this(webUiConfig, injector, Duration.ofSeconds(injector.getInstance(Key.get(Integer.class, Names.named(HOME_SUMMARIES_QUERY_TIME_BUDGET_IN_SECONDS)))));
    }

    /// A constructor for tests that require a custom budget for the time of queries.
    ///
    public MenuItemSummaryResourceFactory(final IWebUiConfig webUiConfig, final Injector injector, final Duration queryTimeBudget) {
        this.webUiConfig = webUiConfig;
        this.queryTimeBudget = queryTimeBudget;
        this.restUtil = injector.getInstance(RestServerUtil.class);
        this.companionFinder = injector.getInstance(ICompanionObjectFinder.class);
        this.critGenerator = injector.getInstance(ICriteriaGenerator.class);
        this.entityFactory = injector.getInstance(EntityFactory.class);
        this.userProvider = injector.getInstance(IUserProvider.class);
        this.sharingModel = injector.getInstance(ICentreConfigSharingModel.class);
        this.authorisationModel = injector.getInstance(IAuthorisationModel.class);
        this.securityTokenProvider = injector.getInstance(ISecurityTokenProvider.class);
        this.deviceProvider = injector.getInstance(IDeviceProvider.class);
        this.dates = injector.getInstance(IDates.class);
    }

    @Override
    public void handle(final Request request, final Response response) {
        super.handle(request, response);

        if (Method.GET.equals(request.getMethod())) {
            new MenuItemSummaryResource(
                    (String) request.getAttributes().get(ITEM_TYPE),
                    queryTimeBudget,
                    webUiConfig,
                    restUtil,
                    companionFinder,
                    critGenerator,
                    entityFactory,
                    userProvider,
                    sharingModel,
                    authorisationModel,
                    securityTokenProvider,
                    deviceProvider,
                    dates,
                    getContext(),
                    request,
                    response
            ).handle();
        }
    }

}
