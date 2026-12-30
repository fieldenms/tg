package ua.com.fielden.platform.web.test.server.config;

import com.google.inject.Injector;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.sample.domain.TgExpressionSupport;
import ua.com.fielden.platform.ui.menu.sample.MiTgEntityWithDslText;
import ua.com.fielden.platform.web.PrefDim;
import ua.com.fielden.platform.web.action.CentreConfigurationWebUiConfig.CentreConfigActions;
import ua.com.fielden.platform.web.app.config.IWebUiBuilder;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.centre.api.impl.EntityCentreBuilder;
import ua.com.fielden.platform.web.interfaces.ILayout.Device;
import ua.com.fielden.platform.web.view.master.EntityMaster;
import ua.com.fielden.platform.web.view.master.api.actions.MasterActions;
import ua.com.fielden.platform.web.view.master.api.impl.SimpleMasterBuilder;

import java.util.Optional;

import static ua.com.fielden.platform.web.PrefDim.mkDim;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutComposer.*;

/// Web UI configuration for [TgEntityWithDslText], which is an example of editors for text in a domain-specific language.
///
/// Both editors of the master are supported by [TgExpressionSupport].
/// The height of the one for the expression can be changed by the user, and that for the condition follows the text.
///
public class TgEntityWithDslTextWebUiConfig {

    private static final PrefDim MASTER_DIM = mkDim(720, 560);

    public final EntityCentre<TgEntityWithDslText> centre;
    public final EntityMaster<TgEntityWithDslText> master;

    public static TgEntityWithDslTextWebUiConfig register(final Injector injector, final IWebUiBuilder builder) {
        return new TgEntityWithDslTextWebUiConfig(injector, builder);
    }

    private TgEntityWithDslTextWebUiConfig(final Injector injector, final IWebUiBuilder builder) {
        centre = createCentre(injector);
        builder.register(centre);
        master = createMaster(injector);
        builder.register(master);
    }

    private EntityCentre<TgEntityWithDslText> createCentre(final Injector injector) {
        final String layout = mkGridForCentre(1, 2);
        final var editAction = StandardActions.EDIT_ACTION.mkAction(TgEntityWithDslText.class);

        final var centreConfig = EntityCentreBuilder.centreFor(TgEntityWithDslText.class)
                .addTopAction(StandardActions.NEW_ACTION.mkAction(TgEntityWithDslText.class)).also()
                .addTopAction(StandardActions.DELETE_ACTION.mkAction(TgEntityWithDslText.class)).also()
                .addTopAction(CentreConfigActions.CUSTOMISE_COLUMNS_ACTION.mkAction())
                .addCrit("this").asMulti().autocompleter(TgEntityWithDslText.class).also()
                .addCrit("desc").asMulti().text()
                .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
                .setLayoutFor(Device.TABLET, Optional.empty(), layout)
                .setLayoutFor(Device.MOBILE, Optional.empty(), layout)

                .addProp("this").order(1).asc().width(100).withAction(editAction).also()
                .addProp("desc").minWidth(200).also()
                .addProp("expression").minWidth(200).also()
                .addProp("condition").minWidth(200)
                .addPrimaryAction(editAction)
                .build();

        return new EntityCentre<>(MiTgEntityWithDslText.class, centreConfig, injector);
    }

    private EntityMaster<TgEntityWithDslText> createMaster(final Injector injector) {
        final String layout = mkVarGridForMasterFitWidth(2, 3, 1, 1);
        final String mobileLayout = mkGridForMasterFitWidth(7, 1);

        final var masterConfig = new SimpleMasterBuilder<TgEntityWithDslText>().forEntity(TgEntityWithDslText.class)
                .addProp("key").asSinglelineText().also()
                .addProp("desc").asSinglelineText().also()
                .addProp("parent").asAutocompleter().also()
                .addProp("forFuelUsage").asCheckbox().also()
                .addProp("locked").asCheckbox().also()
                .addProp("expression").asDslText(TgExpressionSupport.class).withHeight(80).withMinHeight(40).also()
                .addProp("condition").asDslText(TgExpressionSupport.class).withMinHeight(40).also()
                .addAction(MasterActions.REFRESH).shortDesc("Cancel").longDesc("Cancel action")
                .addAction(MasterActions.SAVE)
                .setActionBarLayoutFor(Device.DESKTOP, Optional.empty(), mkActionLayoutForMaster())
                .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
                .setLayoutFor(Device.TABLET, Optional.empty(), layout)
                .setLayoutFor(Device.MOBILE, Optional.empty(), mobileLayout)
                .withDimensions(MASTER_DIM)
                .done();

        return new EntityMaster<>(TgEntityWithDslText.class, masterConfig, injector);
    }

}
