package ua.com.fielden.platform.web.resources.test;

import org.apache.commons.lang3.StringUtils;
import ua.com.fielden.platform.basic.config.Workflows;
import ua.com.fielden.platform.dom.InnerTextElement;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.sample.domain.TgEntityWithPropertyDependency;
import ua.com.fielden.platform.sample.domain.TgGeneratedEntity;
import ua.com.fielden.platform.sample.domain.TgGeneratedEntityGenerator;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.sample.domain.TgVehicleMake;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.security.AuditModuleToken;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.ui.menu.sample.MiTgEntityWithPropertyDependency;
import ua.com.fielden.platform.ui.menu.sample.MiTgGeneratedEntity;
import ua.com.fielden.platform.web.app.config.IWebUiBuilder;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.custom_view.AbstractCustomView;
import ua.com.fielden.platform.web.interfaces.IRenderable;
import ua.com.fielden.platform.web.resources.webui.AbstractWebUiConfig;
import ua.com.fielden.platform.web.resources.webui.UserRoleWebUiConfig;
import ua.com.fielden.platform.web.resources.webui.UserWebUiConfig;
import ua.com.fielden.platform.web.resources.webui.test_entities.Action1;
import ua.com.fielden.platform.web.resources.webui.test_entities.Action2;
import ua.com.fielden.platform.web.resources.webui.test_entities.Action3;
import ua.com.fielden.platform.web.resources.webui.test_entities.Action3Producer;
import ua.com.fielden.platform.web.resources.webui.test_entities.DslSupportForTest;
import ua.com.fielden.platform.web.resources.webui.test_entities.DslSupportWithoutToken;
import ua.com.fielden.platform.web.resources.webui.test_entities.MiTgVehicle;
import ua.com.fielden.platform.web.resources.webui.test_entities.OpenTgVehicleMakeMasterAction;
import ua.com.fielden.platform.web.resources.webui.test_entities.OpenTgVehicleMakeMasterActionProducer;
import ua.com.fielden.platform.web.test.eventsources.TgPersistentEntityWithPropertiesEventSrouce;
import ua.com.fielden.platform.web.view.master.EntityMaster;
import ua.com.fielden.platform.web.view.master.api.actions.MasterActions;
import ua.com.fielden.platform.web.view.master.api.impl.SimpleMasterBuilder;

import java.util.Optional;
import java.util.Properties;
import java.util.Set;

import static ua.com.fielden.platform.web.centre.api.actions.impl.EntityActionBuilder.action;
import static ua.com.fielden.platform.web.centre.api.context.impl.EntityCentreContextSelector.context;
import static ua.com.fielden.platform.web.centre.api.impl.EntityCentreBuilder.centreFor;
import static ua.com.fielden.platform.web.interfaces.ILayout.Device.DESKTOP;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutBuilder.cell;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutComposer.mkActionLayoutForMaster;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutComposer.mkGridForCentre;
import static ua.com.fielden.platform.web.view.master.EntityMaster.noUiFunctionalMaster;
import static ua.com.fielden.platform.web.view.master.api.compound.Compound.openEdit;

/// Web UI configuration for web resource tests.
///
/// @see WebResourcesTestRunner
///
class WebUiConfig extends AbstractWebUiConfig {

    private final String domainName;
    private final String path;
    private final int port;

    public WebUiConfig(final Properties props) {
        super("TG Test Application",
              Workflows.valueOf(props.getProperty("workflow")),
              new String[0],
              Boolean.valueOf(props.getProperty("independent.time.zone")),
              Optional.empty(),
              Optional.of("https://www.google.com"));
        if (StringUtils.isEmpty(props.getProperty("web.domain")) || StringUtils.isEmpty(props.getProperty("web.path"))) {
            throw new IllegalArgumentException("Both the domain name and application binding path should be specified.");
        }
        this.domainName = props.getProperty("web.domain");
        this.path = props.getProperty("web.path");
        this.port = Integer.valueOf(props.getProperty("port"));
    }

    @Override
    public String getDomainName() {
        return domainName;
    }

    @Override
    public String getPath() {
        return path;
    }

    @Override
    public void initConfiguration() {
        super.initConfiguration();

        final IWebUiBuilder builder = configApp();

        builder.register(noUiFunctionalMaster(Action1.class, injector()));
        builder.register(noUiFunctionalMaster(Action2.class, injector()));
        builder.register(noUiFunctionalMaster(Action3.class, Action3Producer.class, injector()));
        builder.registerExtraAction(action(Action3.class)
                                    .withTinyHyperlink(Action3.ACTION_ID_ACTION3)
                                    .withContext(context()
                                                 .withSelectedEntities()
                                                 .withComputation((_, _) -> Action3.COMPUTED_STRING_VALUE)
                                                 .build())
                                    .build());

        final var vehicleModelMaster = builder.register(createEmptyMaster(TgVehicleModel.class));

        builder.register(new EntityMaster<>(
                TgEntityWithDslText.class,
                new SimpleMasterBuilder<TgEntityWithDslText>().forEntity(TgEntityWithDslText.class)
                        .addProp("key").asDslText(DslSupportWithoutToken.class).also()
                        .addProp("desc").asMultilineText().also()
                        .addProp("expression").asDslText(DslSupportForTest.class).also()
                        .addProp("condition").asDslText(DslSupportForTest.class).also()
                        .addAction(MasterActions.SAVE)
                        .setActionBarLayoutFor(DESKTOP, Optional.empty(), mkActionLayoutForMaster())
                        .setLayoutFor(DESKTOP, Optional.empty(), cell().toString())
                        .done(),
                injector()));

        // A standalone centre of the platform, for tests of Entity Centre configurations.
        final var userRoleConfig = UserRoleWebUiConfig.register(injector(), builder);
        final var userRoleCentre = builder.register(userRoleConfig.centre);

        // Masters for tests of recent records: a simple one, a compound one, and a compound one that is not guarded by a token.
        builder.register(userRoleConfig.master);
        UserWebUiConfig.register(injector(), builder);
        builder.register(noUiFunctionalMaster(OpenTgVehicleMakeMasterAction.class, OpenTgVehicleMakeMasterActionProducer.class, injector()));
        builder.registerOpenMasterAction(TgVehicleMake.class, openEdit(OpenTgVehicleMakeMasterAction.class, "Make", null));
        // Vehicles have no master, and there is no token to open the one for their models.
        builder.includeIntoRecentRecords(Set.of(UserRole.class, User.class, UserAndRoleAssociation.class, TgVehicleMake.class))
               .includeIntoRecentRecords(Set.of(TgVehicle.class, TgVehicleModel.class));

        // Standalone centres, for tests of the Home cards of menu items.
        final var vehicleCentre = builder.register(createVehicleCentre());
        final var centreWithRequiredCriterion = builder.register(createCentreWithRequiredCriterion());
        final var centreWithGenerator = builder.register(createCentreWithGenerator());

        final var customViewInMainMenu = new CustomViewInMainMenu();
        builder.addCustomView(customViewInMainMenu);
        builder.addCustomView(new CustomViewOutsideMainMenu());

        // The main menu, for tests of authorisation by the access tokens of its items.
        configDesktopMainMenu()
                .addModule("Users").description("Users").securityToken(AuditModuleToken.class)
                    .icon("").detailIcon("").glyph("tg-glyphs:people").bgColor("").captionBgColor("")
                    .menu()
                        .addMenuItem("User Role").description("User Role").centre(userRoleCentre).done()
                        .addMenuItem("Custom View").description("Custom View").view(customViewInMainMenu).done()
                        .addMenuItem("Home Cards").description("Home Cards")
                            .addMenuItem("Vehicle").description("Vehicle").centre(vehicleCentre).done()
                            .addMenuItem("Required Criterion").description("Required Criterion").centre(centreWithRequiredCriterion).done()
                            .addMenuItem("Generator").description("Generator").centre(centreWithGenerator).done()
                        .done()
                    .done()
                .done()
                .addModule("Vehicles").description("Vehicles")
                    .icon("").detailIcon("").bgColor("").captionBgColor("")
                    .menu()
                        .addMenuItem("Vehicle").description("Vehicle").centre(vehicleCentre).done()
                    .done()
                .done();
        configMobileMainMenu()
                .addModule("Users on Mobile").description("Users on Mobile")
                    .icon("").detailIcon("").bgColor("").captionBgColor("")
                    .menu()
                        .addMenuItem("User Role on Mobile").description("User Role on Mobile").centre(userRoleCentre).done()
                        .addMenuItem("Vehicle Model on Mobile").description("Vehicle Model on Mobile").master(vehicleModelMaster).done()
                    .done()
                .done()
                // The same module as on desktop, with one of its items missing, and another one that is only here.
                .addModule("Users").description("Users")
                    .icon("").detailIcon("").bgColor("").captionBgColor("")
                    .menu()
                        .addMenuItem("User Role").description("User Role").centre(userRoleCentre).done()
                        .addMenuItem("Vehicle Model").description("Vehicle Model").master(vehicleModelMaster).done()
                        .addMenuItem("Home Cards").description("Home Cards")
                            .addMenuItem("Vehicle").description("Vehicle").centre(vehicleCentre).done()
                        .done()
                    .done()
                .done();
    }

    @Override
    public int getPort() {
        return port;
    }

    private static abstract class TestCustomView extends AbstractCustomView {

        private TestCustomView(final String viewName) {
            super(viewName);
        }

        @Override
        public IRenderable build() {
            return () -> new InnerTextElement("The content of [%s].".formatted(getViewName()));
        }
    }

    private static class CustomViewInMainMenu extends TestCustomView {
        private CustomViewInMainMenu() {
            super("custom-view-in-main-menu");
        }
    }

    private static class CustomViewOutsideMainMenu extends TestCustomView {
        private CustomViewOutsideMainMenu() {
            super("custom-view-outside-main-menu");
        }
    }

    /// A centre, in which the marked summaries are neither the first ones nor next to each other, and reading of property `price` is guarded by a token.
    /// It has an event source, and a minimum interval between automatic refreshes.
    ///
    private EntityCentre<TgVehicle> createVehicleCentre() {
        return new EntityCentre<>(MiTgVehicle.class, centreFor(TgVehicle.class)
                .hasEventSource(TgPersistentEntityWithPropertiesEventSrouce.class)
                .withMinAutoRefreshInterval(300)
                .withRefreshPrompt()
                .addCrit("this").asMulti().autocompleter(TgVehicle.class).also()
                .addCrit("price").asRange().decimal()
                .setLayoutFor(DESKTOP, Optional.empty(), mkGridForCentre(1, 2))
                .addProp("this").withSummary("total_count", "COUNT(SELF)", "Count:The number of matching vehicles.").also()
                .addProp("price").withSummary("sum_price", "SUM(price)", "Sum:The total price.").showOnHome()
                                 .withSummary("max_price", "MAX(price)", "Max:The maximum price.").also()
                .addProp("purchasePrice").withSummary("sum_purchase_price", "SUM(purchasePrice)", "Total Purchase Price", 20, 4).showOnHome()
                .build(), injector());
    }

    private EntityCentre<TgEntityWithPropertyDependency> createCentreWithRequiredCriterion() {
        return new EntityCentre<>(MiTgEntityWithPropertyDependency.class, centreFor(TgEntityWithPropertyDependency.class)
                .addCrit("critOnlySingleProp").asSingle().date()
                .setLayoutFor(DESKTOP, Optional.empty(), mkGridForCentre(1, 1))
                .addProp("this")
                .build(), injector());
    }

    private EntityCentre<TgGeneratedEntity> createCentreWithGenerator() {
        return new EntityCentre<>(MiTgGeneratedEntity.class, centreFor(TgGeneratedEntity.class)
                .addCrit("createdBy").asMulti().autocompleter(User.class)
                .setLayoutFor(DESKTOP, Optional.empty(), mkGridForCentre(1, 1))
                .withGenerator(TgGeneratedEntity.class, TgGeneratedEntityGenerator.class)
                .addProp("entityKey").withSummary("total_count", "COUNT(SELF)", "Count")
                .build(), injector());
    }

    private <E extends AbstractEntity<?>> EntityMaster<E> createEmptyMaster(final Class<E> entityType) {
        return new EntityMaster<>(
                entityType,
                new SimpleMasterBuilder<E>().forEntity(entityType)
                        .addAction(MasterActions.SAVE)
                        .setActionBarLayoutFor(DESKTOP, Optional.empty(), mkActionLayoutForMaster())
                        .setLayoutFor(DESKTOP, Optional.empty(), cell().toString())
                        .done(),
                injector());
    }

}
