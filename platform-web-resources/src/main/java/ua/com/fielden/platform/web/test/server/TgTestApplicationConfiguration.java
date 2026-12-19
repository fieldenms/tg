package ua.com.fielden.platform.web.test.server;

import com.google.inject.Injector;
import com.google.inject.Key;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.eclipse.jetty.server.Server;
import org.restlet.Component;
import ua.com.fielden.platform.cypher.SessionIdentifierGenerator;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.ioc.NewUserEmailNotifierIocModule;
import ua.com.fielden.platform.security.annotations.SessionHashingKey;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.factories.webui.LoginCompleteResetResourceFactory;
import ua.com.fielden.platform.web.factories.webui.LoginInitiateResetResourceFactory;
import ua.com.fielden.platform.web.factories.webui.LoginResourceFactory;
import ua.com.fielden.platform.web.factories.webui.LogoutResourceFactory;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.webui.LoginCompleteResetResource;
import ua.com.fielden.platform.web.resources.webui.LoginInitiateResetResource;
import ua.com.fielden.platform.web.resources.webui.LoginResource;
import ua.com.fielden.platform.web.resources.webui.LogoutResource;
import ua.com.fielden.platform.web.sse.resources.SseServlet;
import ua.com.fielden.platform.web.test.config.ApplicationDomain;

import java.util.Optional;
import java.util.Properties;

/**
 * Configuration point for Web UI Testing Server.
 *
 * @author TG Team
 *
 */
public class TgTestApplicationConfiguration extends Component {
    private static final Logger LOGGER = LogManager.getLogger(TgTestApplicationConfiguration.class);

    private final Injector injector;
    private final Optional<Server> maybeSseServer;

    public TgTestApplicationConfiguration(final Properties props) {
        // /////////////////////////////////////////////////////
        // ////// configure Hibernate and Guice injector ///////
        // /////////////////////////////////////////////////////
        try {
            // create application IoC module and injector
            final var appDomain = new ApplicationDomain();
            final TgTestWebApplicationServerIocModule module = new TgTestWebApplicationServerIocModule(
                    appDomain,
                    appDomain.domainTypes(),
                    props);
            injector = new ApplicationInjectorFactory()
                    .add(module)
                    .add(new DataFilterTestIocModule())
                    .add(new NewUserEmailNotifierIocModule())
                    .getInjector();

            // create and configure REST server utility
            final RestServerUtil serverRestUtil = injector.getInstance(RestServerUtil.class);

            // //////////////////////////////////////////////////////////////
            // ///// Create a component with an HTTP server connector ///////
            // //////////////////////////////////////////////////////////////
            // Attach applications to the default host
            // application configuration
            final IWebUiConfig webApp = injector.getInstance(IWebUiConfig.class);

            maybeSseServer = SseServlet.createSseService(
                    props,
                    webApp.getEventSourceEmitterRegister(),
                    injector.getInstance(ICompanionObjectFinder.class),
                    injector.getInstance(Key.get(String.class, SessionHashingKey.class)),
                    injector.getInstance(SessionIdentifierGenerator.class),
                    LOGGER);

            // attach system resources, which should be beyond the version scope
            // the interactive login page resource is considered one of the system resources, which does not require guarding
            getDefaultHost().attach(LoginResource.BINDING_PATH, new LoginResourceFactory(injector.getInstance(RestServerUtil.class), injector));
            getDefaultHost().attach(LoginInitiateResetResource.BINDING_PATH, new LoginInitiateResetResourceFactory(injector));
            getDefaultHost().attach(LoginCompleteResetResource.BINDING_PATH, new LoginCompleteResetResourceFactory(injector, "Robust solutions serve the sociaty well."));
            getDefaultHost().attach(LogoutResource.BINDING_PATH, new LogoutResourceFactory(webApp.getDomainName(), webApp.getPath(), injector));

            // FIXME The old resources need to be completely removed from the platform
//            getDefaultHost().attach(
//                    "/system",//
//                    new SystemResources(//
//                            getContext().createChildContext(),//
//                            new UserAuthResourceFactory(injector, serverRestUtil), //
//                            injector,//
//                            injector.getInstance(EntityFactory.class),//
//                            serverRestUtil,//
//                            "/login",//
//                            props.getProperty("dependencies.location"),//
//                            "<h3>Web UI Testing Server</h3> This is a testing server for Trident Genesis platform Web UI module."
//                    )
//            );

            // FIXME The old resources need to be completely removed from the platform
            // attach application specific resources, which are versioned
//            getDefaultHost().attach("/v1",//
//                    new TgTestServerApplication(
//                            "Web UI Testing Server", //
//                            getContext().createChildContext(),//
//                            injector,//
//                            injector.getInstance(EntityFactory.class),//
//                            serverRestUtil,//
//                            props.getProperty("attachments.location"),//
//                            BasicServerApplication.companionObjectTypes(applicationDomainProvider.domainTypes()))
//                    );

            getDefaultHost().attach( // TODO potentially versioning is desirable "/v1"
                    new WebUiResources(
                            getContext().createChildContext(), injector,
                            "TG Web UI Testing Server", "The testing server for Trident Genesis platform Web UI module", "FMS", "R&D Team", webApp
                    ));

        } catch (final Exception e) {
            e.printStackTrace();
            throw new IllegalStateException(e);
        }
    }

    /// Starts the SSE service, unless it is disabled with application property `sse.enabled`.
    ///
    public void startSseService() throws Exception {
        if (maybeSseServer.isPresent()) {
            final var sseServer = maybeSseServer.get();
            sseServer.setStopAtShutdown(true);
            sseServer.start();
            LOGGER.info("SSE service started.");
        }
    }

    public Injector injector() {
        return injector;
    }
}
