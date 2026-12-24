package ua.com.fielden.platform.web.resources.webui;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.name.Names;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.validator.routines.UrlValidator;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.attachment.AttachmentPreviewEntityAction;
import ua.com.fielden.platform.audit.AuditUtils;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.basic.config.Workflows;
import ua.com.fielden.platform.criteria.generator.ICriteriaGenerator;
import ua.com.fielden.platform.entity.*;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.menu.Menu;
import ua.com.fielden.platform.menu.MenuFavouriteAction;
import ua.com.fielden.platform.menu.MenuFavouritesOrderAction;
import ua.com.fielden.platform.menu.MenuGroupCollapseAction;
import ua.com.fielden.platform.menu.MenuNavigationAction;
import ua.com.fielden.platform.menu.MenuOrderSaveAction;
import ua.com.fielden.platform.menu.exceptions.MenuInitialisationException;
import ua.com.fielden.platform.ref_hierarchy.ReferenceHierarchy;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.types.try_wrapper.TryWrapper;
import ua.com.fielden.platform.types.tuples.T2;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.utils.ResourceLoader;
import ua.com.fielden.platform.utils.StreamUtils;
import ua.com.fielden.platform.web.action.CentreConfigurationWebUiConfig;
import ua.com.fielden.platform.web.action.StandardMastersWebUiConfig;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.app.config.IWebUiBuilder;
import ua.com.fielden.platform.web.app.config.WebUiBuilder;
import ua.com.fielden.platform.web.audit.IAuditWebUiConfigFactory;
import ua.com.fielden.platform.web.centre.CentreConfigShareAction;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.centre.api.actions.EntityActionConfig;
import ua.com.fielden.platform.web.centre.exceptions.EntityCentreConfigurationException;
import ua.com.fielden.platform.web.custom_view.AbstractCustomView;
import ua.com.fielden.platform.web.interfaces.DeviceProfile;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.ioc.exceptions.MissingWebResourceException;
import ua.com.fielden.platform.web.menu.IMainMenuBuilder;
import ua.com.fielden.platform.web.menu.impl.MainMenuBuilder;
import ua.com.fielden.platform.web.minijs.JsCode;
import ua.com.fielden.platform.web.ref_hierarchy.ReferenceHierarchyWebUiConfig;
import ua.com.fielden.platform.web.resources.webui.exceptions.InvalidUiConfigException;
import ua.com.fielden.platform.web.sse.EventSourceDispatchingEmitter;
import ua.com.fielden.platform.web.sse.IEventSource;
import ua.com.fielden.platform.web.sse.IEventSourceEmitterRegister;
import ua.com.fielden.platform.web.view.master.EntityMaster;
import ua.com.fielden.platform.web.view.master.api.actions.impl.MasterActionOptions;
import ua.com.fielden.platform.web.view.master.api.actions.pre.IPreAction;

import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static java.lang.String.format;
import static java.lang.String.join;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Arrays.asList;
import static java.util.Arrays.stream;
import static java.util.Optional.of;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toSet;
import static org.apache.commons.lang3.StringUtils.containsAny;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static org.apache.commons.validator.routines.UrlValidator.ALLOW_LOCAL_URLS;
import static ua.com.fielden.platform.cypher.Checksum.sha256;
import static ua.com.fielden.platform.error.Result.failuref;
import static ua.com.fielden.platform.error.Result.successful;
import static ua.com.fielden.platform.types.Hyperlink.SupportedProtocols.HTTPS;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.ResourceLoader.getStream;
import static ua.com.fielden.platform.utils.ResourceLoader.getText;
import static ua.com.fielden.platform.web.centre.CentreUpdater.getDefaultCentre;
import static ua.com.fielden.platform.web.centre.api.actions.impl.EntityActionBuilder.action;
import static ua.com.fielden.platform.web.centre.api.context.impl.EntityCentreContextSelector.context;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.MOBILE;
import static ua.com.fielden.platform.web.minijs.JsCode.jsCode;
import static ua.com.fielden.platform.web.resources.webui.AppIndexResource.FILE_APP_INDEX_HTML;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.SAVE_OWN_COPY_MSG;
import static ua.com.fielden.platform.web.resources.webui.FileResource.generateFileName;
import static ua.com.fielden.platform.web.resources.webui.LoginInitiateResetResource.FILE_APP_LOGIN_INITIATE_RESET_HTML;
import static ua.com.fielden.platform.web.view.master.api.actions.impl.MasterActionOptions.ALL_OFF;

/**
 * The base implementation for Web UI configuration, which should be inherited from in concrete applications for defining the final application specific Web UI configuration.
 * <p>
 * Method {@link IWebUiConfig#initConfiguration()} should be implemented in the application specific Web UI configuration, where menus, entity centres and entity master should be
 * registered by obtaining corresponding builders via methods {@link #configApp()} and {@link #configDesktopMainMenu()}.
 *
 * @author TG Team
 *
 */
public abstract class AbstractWebUiConfig implements IWebUiConfig {
    private final Logger logger = LogManager.getLogger(getClass());
    private static final String ERR_IN_COMPOUND_EMITTER = "Event source compound emitter should have cought this error. Something went wrong in WebUiConfig.";
    public static final String ERR_APP_VERSION_LINE_BREAK = "Neither the application version [%s] nor the deployment id [%s] may contain a line break, as they are announced to clients on separate lines.";
    private static final String CREATE_DEFAULT_CONFIG_INFO = "Creating default configurations for [%s]-typed centres (caching)...";
    private static final int DEFAULT_EXTERNAL_SITE_EXPIRY_DAYS = 183;

    /// Alternative names of the file with all client-side application resources, as substituted for `@startupResources` in `index.html` (see [#genAppIndex()]).
    /// A development workflow references the unvulcanised one, all others -- the vulcanised one, produced by `VulcanizingUtility`.
    ///
    public static final String
        STARTUP_RESOURCES_ORIGIN = "startup-resources-origin",
        STARTUP_RESOURCES_VULCANIZED = "startup-resources-vulcanized";

    private final String title;
    private final Optional<String> ideaUri;
    private String panelColor = "";
    private String watermark = "";
    private String watermarkStyle = "";
    private String homeBackgroundImage = "";
    private String homeBackgroundColor = "";
    private String homeBackgroundImageStyle = "";
    private WebUiBuilder webUiBuilder;
    private Injector injector;

    private final EventSourceDispatchingEmitter dispatchingEmitter;

    private int minDesktopWidth = 980, minTabletWidth = 768;
    private String locale = "en-AU";
    private String dateFormat = "DD/MM/YYYY";
    private String timeFormat = "h:mm A";
    private String timeWithMillisFormat = "h:mm:ss.SSS A";

    protected MainMenuBuilder desktopMainMenuConfig;
    protected MainMenuBuilder mobileMainMenuConfig;

    /**
     * The paths for any kind of file resources that are needed for a web-client.
     * These are mapped to the '/resources/' router path.
     * Also, these resource paths might be augmented with other custom paths.
     * When a web-client requests a resource, then the application will search for that resource in these paths, starting with the custom paths.
     */
    private final List<String> resourcePaths;
    private final Workflows workflow;
    private final SequencedMap<String, String> checksums;

    /// Identifies the client build, derived from [#checksums].
    /// Those change whenever vulcanised resources are rebuilt and changed, and so upon every release with client app modifications.
    ///
    private final String buildId;

    private final boolean independentTimeZone;
    private final String masterActionOptions;

    /**
     * Holds the map between embedded entity centres' menu item types and [entity centre, entity master] pair.
     * It is calculated upon first use, see {@link #getEmbeddedCentres()}.
     */
    private volatile Map<Class<? extends MiWithConfigurationSupport<?>>, T2<EntityCentre<?>, EntityMaster<? extends AbstractEntity<?>>>> embeddedCentreMap;

    /**
     * Creates abstract {@link IWebUiConfig}.
     *
     * @param title  application title displayed by the web client.
     * @param workflow  indicates development or deployment workflow, which affects how web resources get loaded.
     * @param externalResourcePaths  additional root paths for file resources (see {@link #resourcePaths} for more information).
     * @param independentTimeZone  if {@code true} is passed then user requests are treated as if they are made from the same timezone as defined for the application server.
     * @param masterActionOptions  determines what options are available for master's save and cancel actions.
     * @param ideaUri  an optional idea page URI.
     */
    public AbstractWebUiConfig(
            final String title,
            final Workflows workflow,
            final String[] externalResourcePaths,
            final boolean independentTimeZone,
            final Optional<MasterActionOptions> masterActionOptions,
            final Optional<String> ideaUri)
    {
        this.title = title;
        this.ideaUri = ideaUri.map(uri -> validateIdeaUri(uri).getInstanceOrElseThrow());
        this.independentTimeZone = independentTimeZone;
        this.masterActionOptions = masterActionOptions.orElse(ALL_OFF).name();
        this.webUiBuilder = new WebUiBuilder(this);
        this.dispatchingEmitter = new EventSourceDispatchingEmitter(this::appVersionAnnouncement);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                logger.info("Closing Event Source Dispatching Emitter with all registered emitters...");
                dispatchingEmitter.close();
            } catch (final Exception ex) {
                logger.error("Closing Event Source Dispatching Emitter encountered an error.", ex);
            }
        }));
        this.desktopMainMenuConfig = new MainMenuBuilder(this);
        this.mobileMainMenuConfig = new MainMenuBuilder(this);

        this.workflow = workflow;

        final LinkedHashSet<String> allResourcePaths = new LinkedHashSet<>();
        allResourcePaths.addAll(asList("", "ua/com/fielden/platform/web/"));
        allResourcePaths.addAll(asList(externalResourcePaths));
        this.resourcePaths = new ArrayList<>(Collections.unmodifiableSet(allResourcePaths));
        Collections.reverse(this.resourcePaths);

        final ObjectMapper objectMapper = new ObjectMapper();
        try {
            checksums = objectMapper.readValue(getStream(generateFileName(resourcePaths, "checksums.json")), LinkedHashMap.class);
        } catch (final Exception ex) {
            throw new MissingWebResourceException("Could not read checksums from file.", ex);
        }
        buildId = sha256(join("", checksums.values()).getBytes(UTF_8)).substring(0, 7);
    }

    /**
     * The same as {@link #AbstractWebUiConfig}, but without {@code ideaUri}.
     */
    public AbstractWebUiConfig(
            final String title,
            final Workflows workflow,
            final String[] externalResourcePaths,
            final boolean independentTimeZone,
            final Optional<MasterActionOptions> masterActionOptions) {
        this(title, workflow, externalResourcePaths, independentTimeZone, masterActionOptions, Optional.empty());
    }

    /**
     * Creates abstract {@link IWebUiConfig}.
     *
     * @param title -- application title displayed by the web client
     * @param workflow -- indicates development or deployment workflow, which affects how web resources get loaded.
     * @param externalResourcePaths
     * - additional root paths for file resources. (see {@link #resourcePaths} for more information).
     * @param masterActionOptions -- determines what options are available for master's save and cancel actions.
     */
    public AbstractWebUiConfig(final String title, final Workflows workflow, final String[] externalResourcePaths, final Optional<MasterActionOptions> masterActionOptions) {
        this(title, workflow, externalResourcePaths, false, masterActionOptions);
    }

    /**
     * Creates abstract {@link IWebUiConfig}.
     *
     * @param title -- application title displayed by the web client
     * @param workflow -- indicates development or deployment workflow, which affects how web resources get loaded.
     * @param externalResourcePaths
     * - additional root paths for file resources. (see {@link #resourcePaths} for more information).
     * @param independentTimeZone -- if {@code true} is passed then user requests are treated as if they are made from the same timezone as defined for the application server.
     */
    public AbstractWebUiConfig(final String title, final Workflows workflow, final String[] externalResourcePaths, final boolean independentTimeZone) {
        this(title, workflow, externalResourcePaths, independentTimeZone, of(ALL_OFF));
    }

    /**
     * The same as {@link #AbstractWebUiConfig(String, Workflows, String[], boolean), but with the last argument {@code false}.
     * This value is suitable for most applications.
     */
    public AbstractWebUiConfig(final String title, final Workflows workflow, final String[] externalResourcePaths) {
            this(title, workflow, externalResourcePaths, false);
    }

    @Override
    public void initConfiguration() {
        final EntityMaster<Menu> menuMaster = StandardMastersWebUiConfig.createMenuMaster(injector(), desktopMainMenuConfig, mobileMainMenuConfig);
        final EntityMaster<EntityNewAction> genericEntityNewActionMaster = StandardMastersWebUiConfig.createEntityNewMaster(injector());
        final EntityMaster<EntityEditAction> genericEntityEditActionMaster = StandardMastersWebUiConfig.createEntityEditMaster(injector());
        final EntityMaster<ReferenceHierarchy> genericReferenceHierarchyMaster = ReferenceHierarchyWebUiConfig.createReferenceHierarchyMaster(injector());
        final EntityMaster<EntityExportAction> genericEntityExportActionMaster = StandardMastersWebUiConfig.createExportMaster(injector());
        final EntityMaster<AttachmentPreviewEntityAction> attachmentPreviewMaster = StandardMastersWebUiConfig.createAttachmentPreviewMaster(injector());
        final EntityMaster<EntityDeleteAction> genericEntityDeleteActionMaster = EntityMaster.noUiFunctionalMaster(EntityDeleteAction.class, EntityDeleteActionProducer.class, injector());
        final CentreConfigurationWebUiConfig centreConfigurationWebUiConfig = new CentreConfigurationWebUiConfig(injector());
        final EntityMaster<UserDefinableHelp> userDefinableHelpMaster = StandardMastersWebUiConfig.createUserDefinableHelpMaster(injector());
        final EntityMaster<PersistentEntityInfo> persistentEntityInfoMaster = StandardMastersWebUiConfig.createPersistentEntityInfoSimpleMaster(injector());
        final EntityMaster<OpenPersistentEntityInfoAction> persistentEntityInfoCompoundMaster = StandardMastersWebUiConfig.createPersistentEntityInfoCompoundMaster(injector(), webUiBuilder, persistentEntityInfoMaster);
        final var shareEntityActionWebUiConfig = ShareActionWebUiConfig.register(injector());

        AcknowledgeWarningsWebUiConfig.register(injector(), configApp()); // generic TG functionality for warnings acknowledgement

        configApp()
        // register generic actions
        .addMaster(genericEntityNewActionMaster)
        .addMaster(genericEntityEditActionMaster)
        .addMaster(genericReferenceHierarchyMaster)
        .addMaster(attachmentPreviewMaster)
        .addMaster(genericEntityDeleteActionMaster)
        .addMaster(genericEntityExportActionMaster)
        .addMaster(menuMaster)
        // actions that save the menu settings of a user
        .addMaster(EntityMaster.noUiFunctionalMaster(MenuOrderSaveAction.class, injector()))
        .addMaster(EntityMaster.noUiFunctionalMaster(MenuGroupCollapseAction.class, injector()))
        .addMaster(EntityMaster.noUiFunctionalMaster(MenuFavouriteAction.class, injector()))
        .addMaster(EntityMaster.noUiFunctionalMaster(MenuFavouritesOrderAction.class, injector()))
        .addMaster(EntityMaster.noUiFunctionalMaster(MenuNavigationAction.class, injector()))
        .addMaster(userDefinableHelpMaster)
        .addMaster(persistentEntityInfoMaster)
        .addMaster(persistentEntityInfoCompoundMaster)
        // centre configuration management
        .addMaster(centreConfigurationWebUiConfig.centreConfigUpdaterMaster)
        .addMaster(centreConfigurationWebUiConfig.centreColumnWidthConfigUpdaterMaster)
        .addMaster(centreConfigurationWebUiConfig.centrePreferredViewUpdaterMaster)
        // centre config actions
        .addMaster(centreConfigurationWebUiConfig.centreConfigShareActionMaster)
        .addMaster(centreConfigurationWebUiConfig.centreConfigNewActionMaster)
        .addMaster(centreConfigurationWebUiConfig.centreConfigDuplicateActionMaster)
        .addMaster(centreConfigurationWebUiConfig.centreConfigLoadActionMaster)
        .addMaster(centreConfigurationWebUiConfig.centreConfigEditActionMaster)
        .addMaster(centreConfigurationWebUiConfig.centreConfigConfigureActionMaster)
        .addMaster(centreConfigurationWebUiConfig.centreConfigDeleteActionMaster)
        .addMaster(centreConfigurationWebUiConfig.centreConfigSaveActionMaster)
        .addMaster(centreConfigurationWebUiConfig.overrideCentreConfigMaster)
        .addMaster(shareEntityActionWebUiConfig.master)
        ;

        // Register embedded entity centres for audited entity types.
        final var appDomainProvider = injector.getInstance(IApplicationDomainProvider.class);
        final var auditCentreFactory = injector.getInstance(IAuditWebUiConfigFactory.class);
        appDomainProvider.entityTypes().stream().filter(AuditUtils::isAudited).forEach(entityType -> {
            configApp().register(auditCentreFactory.createEmbeddedCentre(entityType));
        });
    }

    @Override
    public final void registerMainMenuItemTokens() {
        injector.getInstance(ISecurityTokenProvider.class).registerMainMenuItemTokens(
                StreamUtils.concat(configDesktopMainMenu().streamMenuItemTokenSpecs(), configMobileMainMenu().streamMenuItemTokenSpecs()).toList());
    }

    @Override
    public IWebUiBuilder configApp() {
        return webUiBuilder;
    }

    @Override
    public IMainMenuBuilder configDesktopMainMenu() {
        return desktopMainMenuConfig;
    }

    @Override
    public IMainMenuBuilder configMobileMainMenu() {
        return mobileMainMenuConfig;
    }

    @Override
    public final String genWebUiPreferences() {
        return getText("ua/com/fielden/platform/web/app/config/tg-app-config.js");
    }

    @Override
    public final String genMainWebUIComponent() {
        final String mainWebUiComponent = ResourceLoader.getText("ua/com/fielden/platform/web/app/tg-app-template.js");
        if (Workflows.deployment == workflow || Workflows.vulcanizing == workflow) {
            return mainWebUiComponent.replace("//@use-empty-console.log", "console.log = () => {};\n");
        } else {
            return mainWebUiComponent;
        }
    }

    @Override
    public final String genAppIndex() {
        final String indexSource = getText("ua/com/fielden/platform/web/index.html");
        if (isDevelopmentWorkflow(this.workflow)) {
            return indexSource.replace("@startupResources", STARTUP_RESOURCES_ORIGIN);
        } else {
            return indexSource.replace("@startupResources", STARTUP_RESOURCES_VULCANIZED);
        }

    }

    @Override
    public IEventSourceEmitterRegister getEventSourceEmitterRegister() {
        return dispatchingEmitter;
    }

    @Override
    public IWebUiConfig createAndRegisterEventSource(final Class<? extends IEventSource> eventSourceClass) {
        try {
            dispatchingEmitter.createAndRegisterEventSource(eventSourceClass, () -> injector.getInstance(eventSourceClass));
        } catch (final Exception ex) {
            logger.error(ex);
            throw new InvalidUiConfigException(ERR_IN_COMPOUND_EMITTER, ex);
        }

        return this;
    }

    private static boolean isDevelopmentWorkflow(final Workflows workflow) {
        return Workflows.development == workflow || Workflows.vulcanizing == workflow;
    }

    /**
     * Returns the map of entity masters for this web application.
     *
     * @return
     */
    @Override
    public final Map<Class<? extends AbstractEntity<?>>, EntityMaster<? extends AbstractEntity<?>>> getMasters() {
        return webUiBuilder.getMasters();
    }

    /**
     * Returns the map of entity centres for this web application.
     *
     * @return
     */
    @Override
    public final Map<Class<? extends MiWithConfigurationSupport<?>>, EntityCentre<?>> getCentres() {
        return webUiBuilder.getCentres();
    }

    @Override
    public Stream<EntityActionConfig> streamActionConfigs() {
        return StreamUtils.concat(getCentres().values().stream().flatMap(EntityCentre::streamActionConfigs),
                                  getMasters().values().stream().flatMap(EntityMaster::streamActions),
                                  getExtraActions().stream(),
                                  configDesktopMainMenu().streamActionConfigs(),
                                  configMobileMainMenu().streamActionConfigs());
    }

    @Override
    public Collection<EntityActionConfig> getExtraActions() {
        return webUiBuilder.getExtraActions();
    }

    @Override
    public Map<String, AbstractCustomView> getCustomViews() {
        return webUiBuilder.getCustomViews();
    }

    public void setInjector(final Injector injector) {
        this.injector = injector;
    }

    protected Injector injector() {
        return injector;
    }

    @Override
    public List<String> resourcePaths() {
        return this.resourcePaths;
    }

    @Override
    public Workflows workflow() {
        return workflow;
    }

    @Override
    public final void clearConfiguration() {
        logger.error("Clearing configurations...");
        this.webUiBuilder = new WebUiBuilder(this);
        this.desktopMainMenuConfig = new MainMenuBuilder(this);
        this.mobileMainMenuConfig = new MainMenuBuilder(this);
        this.embeddedCentreMap = null;
        logger.error("Clearing configurations...done");
    }

    /// Takes the device profile from [IDeviceProvider], which every web resource sets for the request it serves.
    ///
    @Override
    public DeviceProfile currentDeviceProfile() {
        return injector().getInstance(IDeviceProvider.class).getDeviceProfile();
    }

    /// Returns the mobile menu for [DeviceProfile#MOBILE], and the desktop menu for any other value, including `null`.
    /// This is the same rule as in `IDeviceProvider.isMobile()`.
    ///
    @Override
    public Menu getMenuEntity(final DeviceProfile deviceProfile) {
        return deviceProfile == MOBILE ? mobileMainMenuConfig.getMenu() : desktopMainMenuConfig.getMenu();
    }

    @Override
    public Optional<String> checksum(final String resourceURI) {
        return ofNullable(checksums.get(resourceURI));
    }

    @Override
    public SequencedSet<String> deploymentResourcePaths() {
        return checksums.keySet().stream()
            .map(path -> switch (path) {
                case FILE_APP_INDEX_HTML -> AppIndexResource.BINDING_PATH;
                case FILE_APP_LOGIN_INITIATE_RESET_HTML -> LoginInitiateResetResource.BINDING_PATH;
                default -> path;
            })
            .collect(toCollection(LinkedHashSet::new));
    }

    @Override
    public boolean independentTimeZone() {
        return independentTimeZone;
    }

    @Override
    public String masterActionOptions() {
        return masterActionOptions;
    }

    /**
     * Returns {@link JsCode} suitable for {@link IPreAction} for centre configuration sharing actions.
     * <p>
     * It makes entity centre's {@code _actionInProgress} property true if the action has started and false if it has completed.
     * This is suitable for asynchronous share actions (e.g. with UI, where Entity Master opens, or without UI but with some custom server-side producer/companion logic).
     * Default Share action is synchronous, client-side-only, action (see {@link #centreConfigShareActions()}).
     */
    protected static JsCode promoteShareActionProgressToCentreActions() {
        return jsCode(
              "if (!action.oldIsActionInProgressChanged) { // 'action' is current tg-ui-action \n"
            + "    action.oldIsActionInProgressChanged = action.isActionInProgressChanged.bind(action);\n"
            + "    action.isActionInProgressChanged = (newValue, oldValue) => {\n"
            + "        action.oldIsActionInProgressChanged(newValue, oldValue);\n"
            + "        self._actionInProgress = newValue; // 'self' is enclosing centre; enhance action's observer for isActionInProgress to set _actionInProgress to whole centre which controls disablement of all other buttons \n"
            + "    };\n"
            + "}\n"
        );
    }

    /**
     * Returns {@link JsCode} suitable for {@link IPreAction} for centre configuration sharing actions.
     * <p>
     * It shows informational toast about inability to share currently loaded configuration (if sharing validation was indeed erroneous).
     */
    protected static JsCode showToastForShareError() {
        return jsCode(
              "if (self.shareError) { // 'self' is enclosing centre \n"
            + "    if (self.shareError === '" + SAVE_OWN_COPY_MSG + "') {\n"
            + "        action.toaster.openToastWithoutEntity(self.shareError, true, self.shareError, false);\n"
            + "    } else {\n"
            + "        action.toaster.openToastWithoutEntity(self.shareError, false, '', false);\n"
            + "    }\n"
            + "}\n"
        );
    }

    /**
     * Returns {@link JsCode} suitable for {@link IPreAction} for centre configuration sharing actions.
     * <p>
     * It copies currently loaded configuration URL (window.location.href) to the clipboard and shows informational message about it (if sharing validation was successful).
     */
    protected static JsCode onSuccessfulShare() {
        return jsCode("""
            if (!self.shareError) { // 'self' is enclosing centre
                self._openShareAction();
            }
            """);
    }

    @Override
    public List<EntityActionConfig> centreConfigShareActions() {
        // default Share action is implemented specially through cached 'shareError' property in its 'preAction';
        // if Share is not possible it shows toast for an error, otherwise it immediately copies a link to the clipboard and shows toast for a success;
        // it is very important to copy link inside preAction as a part of UI callback, otherwise we get permission error in Safari browsers (see #2116)
        return asList(
            action(CentreConfigShareAction.class)
            .withContext(context().withSelectionCrit().build())
            .preAction(() -> jsCode(showToastForShareError().toString() + onSuccessfulShare().toString() + "return Promise.reject('Share action completed.');\n"))
            .icon("tg-icons:share")
            .shortDesc("Share")
            .longDesc("Share centre configuration")
            .withNoParentCentreRefresh()
            .build()
        );
    }

    @Override
    public Optional<EntityActionConfig> findAction(final CharSequence actionIdentifier) {
        return streamActionConfigs().filter(config -> config.actionIdentifier.filter(it -> it.contentEquals(actionIdentifier)).isPresent()).findAny();
    }

    @Override
    public void loadCentreGeneratedTypesAndCriteriaTypes(final Class<?> entityType) {
        final var critGenerator = injector.getInstance(ICriteriaGenerator.class);
        // load all centres (standalone and embedded) for concrete 'entityType' (with their generated types and criteria types)
        final var log = CREATE_DEFAULT_CONFIG_INFO.formatted(entityType.getSimpleName());
        logger.info(log);
        getCentres().entrySet().stream()
            .filter(entry -> entry.getValue().getEntityType().equals(entityType))
            .map(Entry::getKey)
            .forEach(miType -> critGenerator.generateCentreQueryCriteria(getDefaultCentre(miType, this)));
        logger.info(log + "done");
    }

    @Override
    public void createDefaultConfigurationsForAllCentres() {
        final var miTypes = getCentres().keySet();
        final var size = miTypes.size();
        final var logMessage = "Creating default configurations for [%s] centres (caching)...".formatted(size);
        logger.info(logMessage);

        // preload embedded centres map first
        getEmbeddedCentres();

        // preload all registered centres (including embedded) using getDefaultCentre(...) method;
        int embeddedSize = 0, genSize = 0, embeddedGenSize = 0;
        for (final var miType: miTypes) {
            final var isEmbedded = isEmbeddedCentre(miType);
            if (isEmbedded) {
                embeddedSize++;
            }
            // perform default config creation with heavy calculated properties processing:
            //   (use critGenerator.generateCentreQueryCriteria(getDefaultCentre(miType, this))) to generate also criteria entity type)
            final var centreManager = getDefaultCentre(miType, this);
            final var rootType = centreManager.getRepresentation().rootTypes().iterator().next();
            if (!centreManager.getEnhancer().getManagedType(rootType).equals(rootType)) {
                genSize++;
                if (isEmbedded) {
                    embeddedGenSize++;
                }
            }
        }
        logger.info("              all: %s standalone: %s embedded: %s".formatted(size, size - embeddedSize, embeddedSize));
        logger.info("    generated all: %s standalone: %s embedded: %s".formatted(genSize, genSize - embeddedGenSize, embeddedGenSize));
        logger.info(logMessage + "done");
    }

    /**
     * {@inheritDoc}
     * <p>
     * Iterates through all registered {@link EntityMaster}s, determines whether they have embedded centres, and calculates map between {@code miType} of embedded centre and [{@link EntityCentre}; {@link EntityMaster}] pair.
     */
    @Override
    public Map<Class<? extends MiWithConfigurationSupport<?>>, T2<EntityCentre<?>, EntityMaster<? extends AbstractEntity<?>>>> getEmbeddedCentres() {
        final var existingMap = embeddedCentreMap;
        if (existingMap != null) {
            return existingMap;
        }
        // Several requests can be the first to need the map, e.g., those for the summaries of Home cards.
        // Therefore, the map is made available to other threads only once it is complete.
        // Threads that get here at the same time calculate equal maps.
        final var newMap = calculateEmbeddedCentres();
        embeddedCentreMap = newMap;
        return newMap;
    }

    private Map<Class<? extends MiWithConfigurationSupport<?>>, T2<EntityCentre<?>, EntityMaster<? extends AbstractEntity<?>>>> calculateEmbeddedCentres() {
        final String log = "    Calculating embedded centres...";
        logger.info(log);
        final Map<Class<? extends MiWithConfigurationSupport<?>>, T2<EntityCentre<?>, EntityMaster<? extends AbstractEntity<?>>>> map = new ConcurrentHashMap<>();
        for (final EntityMaster<? extends AbstractEntity<?>> master: getMasters().values()) {
            final Optional<EntityCentre<?>> embeddedCentreOpt = master.getEmbeddedCentre();
            if (embeddedCentreOpt.isPresent()) {
                final Class<? extends MiWithConfigurationSupport<?>> miType = embeddedCentreOpt.get().getMenuItemType();
                if (map.containsKey(miType)) {
                    throw new EntityCentreConfigurationException(format("Centre [%s] has been added as embedded for both [%s] and [%s] masters.", miType.getSimpleName(), map.get(miType)._2.getEntityType().getSimpleName(), master.getEntityType().getSimpleName()));
                }
                map.put(miType, t2(embeddedCentreOpt.get(), master));
            }
        }
        logger.info(format(log + "done [%s]", map.size()));
        return map;
    }

    private static Result validateIdeaUri(final String webAddress) {
        if (StringUtils.isBlank(webAddress)) {
            return successful();
        }

        final var validator = new UrlValidator(new String[] { HTTPS.name(), HTTPS.name().toLowerCase() }, ALLOW_LOCAL_URLS);
        if (!validator.isValid(webAddress)) {
            return failuref("Idea URI [%s] is not a valid HTTPS address.", webAddress);
        }
        return successful(webAddress);
    }

    @Override
    public int minDesktopWidth() {
        return minDesktopWidth;
    }

    @Override
    public int minTabletWidth() {
        return minTabletWidth;
    }

    @Override
    public String locale() {
        return locale;
    }

    @Override
    public String dateFormat() {
        return dateFormat;
    }

    @Override
    public String timeFormat() {
        return timeFormat;
    }

    @Override
    public String timeWithMillisFormat() {
        return timeWithMillisFormat;
    }

    @Override
    public String title() {
        return title;
    }

    /// Overridden to combine [#appVersion()] with [#buildId].
    /// A release that rebuilds resources without changing the version is then still announced to clients.
    ///
    /// An application that overrides this should add to `super.deploymentId()`, e.g. a build number, rather than replace it.
    /// Otherwise a release that rebuilds resources without changing the version would no longer be announced.
    ///
    @Override
    public String deploymentId() {
        return "%s|%s".formatted(appVersion(), buildId);
    }

    /// The payload announced to a client upon establishing an SSE connection.
    /// Its first line is displayed to a user, and its second identifies the deployment for comparison.
    ///
    private String appVersionAnnouncement() {
        return appVersionAnnouncement(appVersion(), deploymentId());
    }

    /// Composes the announcement from `appVersion` and `deploymentId`, one per line.
    ///
    /// A line break in either would shift the lines that a client reads, so that it would compare and display the wrong text.
    /// Such values are therefore rejected, and the failure gets logged by `EventSourceDispatchingEmitter`, which then makes no announcement.
    ///
    static String appVersionAnnouncement(final String appVersion, final String deploymentId) {
        if (containsAny(appVersion, '\r', '\n') || containsAny(deploymentId, '\r', '\n')) {
            throw new InvalidUiConfigException(ERR_APP_VERSION_LINE_BREAK.formatted(appVersion, deploymentId));
        }
        return "%s\n%s".formatted(appVersion, deploymentId);
    }

    @Override
    public String ideaUri() {
        return ideaUri.orElse("");
    }

    @Override
    public String mainPanelColor() {
        return panelColor;
    }

    @Override
    public String watermark() {
        return watermark;
    }

    @Override
    public String watermarkStyle() {
        return watermarkStyle;
    }

    @Override
    public String homeBackgroundImage() {
        return homeBackgroundImage;
    }

    @Override
    public String homeBackgroundColor() {
        return homeBackgroundColor;
    }

    @Override
    public String homeBackgroundImageStyle() {
        return homeBackgroundImageStyle;
    }

    @Override
    public Set<Class<? extends AbstractEntity<?>>> typesIncludedIntoRecentRecords() {
        return webUiBuilder.typesIncludedIntoRecentRecords();
    }

    @Override
    public AbstractWebUiConfig setMinDesktopWidth(final int width) {
        this.minDesktopWidth = width;
        return this;
    }

    @Override
    public AbstractWebUiConfig setMinTabletWidth(final int width) {
        this.minTabletWidth = width;
        return this;
    }

    @Override
    public AbstractWebUiConfig setLocale(final String locale) {
        this.locale = locale;
        return this;
    }

    @Override
    public AbstractWebUiConfig setTimeFormat(final String timeFormat) {
        this.timeFormat = timeFormat;
        return this;
    }

    @Override
    public AbstractWebUiConfig setTimeWithMillisFormat(final String timeWithMillisFormat) {
        this.timeWithMillisFormat = timeWithMillisFormat;
        return this;
    }

    @Override
    public AbstractWebUiConfig setDateFormat(final String dateFormat) {
        this.dateFormat = dateFormat;
        return this;
    }

    @Override
    public AbstractWebUiConfig setMainPanelColor(final String panelColor) {
        this.panelColor = panelColor;
        return this;
    }

    public AbstractWebUiConfig setWatermark(final String watermark) {
        this.watermark = watermark;
        return this;
    }

    public AbstractWebUiConfig setWatermarkStyle(final String watermarkStyle) {
        this.watermarkStyle = watermarkStyle;
        return this;
    }

    @Override
    public AbstractWebUiConfig setHomeBackgroundImage(final String image) {
        this.homeBackgroundImage = image;
        return this;
    }

    @Override
    public AbstractWebUiConfig setHomeBackgroundColor(final String color) {
        this.homeBackgroundColor = color;
        return this;
    }

    @Override
    public AbstractWebUiConfig setHomeBackgroundImageStyle(final String imageStyle) {
        this.homeBackgroundImageStyle = imageStyle;
        return this;
    }

    @Override
    public Set<String> siteAllowList() {
        return TryWrapper.Try( () -> stream(injector().getInstance(Key.get(String.class, Names.named("externalSites.allowlist"))).trim().split("\\s*,\\s*"))
                        // Exclude blank entries.
                        .filter(StringUtils::isNotBlank)
                        // Wildcard subdomains should expand to include the corresponding domains.
                        // For example, `*.google.com` should expand to `*.google.com` and `google.com`.
                        .flatMap(site -> site.startsWith("*.") ? Stream.of(site, site.substring(2)) : Stream.of(site))
                        // Convert sites to JavaScript regular expressions.
                        .map(site -> site.toLowerCase().replaceAll("[\"']", "").replace(".", "\\.").replace("*", ".*"))
                        .collect(toSet()))
                .orElseThrow(ex -> new MenuInitialisationException("Could not parse value for 'siteAllowlist': %s".formatted(ex.getMessage())));
    }

    @Override
    public int daysUntilSitePermissionExpires() {
        String expiryDays = injector().getInstance(Key.get(String.class, Names.named("externalSites.expiresIn")));
        return TryWrapper.Try( () -> isEmpty(expiryDays) ? DEFAULT_EXTERNAL_SITE_EXPIRY_DAYS : Integer.parseInt(expiryDays) )
                .orElseThrow(ex -> new MenuInitialisationException("Could not parse value for 'daysUntilSitePermissionExpires': %s".formatted(ex.getMessage())));
    }
}
