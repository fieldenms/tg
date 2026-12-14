package ua.com.fielden.platform.web.factories.webui;

import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.name.Names;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.Restlet;
import org.restlet.data.Method;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.webui.RecentRecordsResource;

import java.time.Duration;

import static ua.com.fielden.platform.ioc.BasicWebServerIocModule.RECENT_RECORDS_QUERY_TIME_BUDGET_IN_SECONDS;

/// A factory for [RecentRecordsResource].
///
public class RecentRecordsResourceFactory extends Restlet {

    public static final String BINDING_PATH = "/recent_records";

    private final IWebUiConfig webUiConfig;
    private final Duration queryTimeBudget;
    private final RestServerUtil restUtil;
    private final ICompanionObjectFinder companionFinder;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;
    private final IDeviceProvider deviceProvider;
    private final IDates dates;

    public RecentRecordsResourceFactory(final IWebUiConfig webUiConfig, final Injector injector) {
        this(webUiConfig, injector, Duration.ofSeconds(injector.getInstance(Key.get(Integer.class, Names.named(RECENT_RECORDS_QUERY_TIME_BUDGET_IN_SECONDS)))));
    }

    /// A constructor for tests that require a custom budget for the time of queries.
    ///
    public RecentRecordsResourceFactory(final IWebUiConfig webUiConfig, final Injector injector, final Duration queryTimeBudget) {
        this.webUiConfig = webUiConfig;
        this.queryTimeBudget = queryTimeBudget;
        this.restUtil = injector.getInstance(RestServerUtil.class);
        this.companionFinder = injector.getInstance(ICompanionObjectFinder.class);
        this.authorisationModel = injector.getInstance(IAuthorisationModel.class);
        this.securityTokenProvider = injector.getInstance(ISecurityTokenProvider.class);
        this.deviceProvider = injector.getInstance(IDeviceProvider.class);
        this.dates = injector.getInstance(IDates.class);
    }

    @Override
    public void handle(final Request request, final Response response) {
        super.handle(request, response);

        if (Method.POST.equals(request.getMethod())) {
            new RecentRecordsResource(
                    queryTimeBudget,
                    webUiConfig,
                    restUtil,
                    companionFinder,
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
