package fielden.test_app.config.fleet_board;

import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.web.centre.api.actions.impl.EntityActionBuilder.action;
import static ua.com.fielden.platform.web.centre.api.actions.multi.EntityMultiActionConfigBuilder.multiAction;
import static ua.com.fielden.platform.web.centre.api.context.impl.EntityCentreContextSelector.context;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutComposer.mkActionLayoutForMaster;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutComposer.mkGridForCentre;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutComposer.mkGridForMaster;
import static ua.com.fielden.platform.web.layout.api.impl.LayoutComposer.mkVarGridForMaster;
import static ua.com.fielden.platform.web.test.server.config.StandardActions.EDIT_ACTION;

import java.util.Optional;

import com.google.inject.Injector;

import fielden.test_app.fleet_board.TgVehicleFleetBoard;
import fielden.test_app.fleet_board.producers.TgVehicleFleetBoardProducer;
import fielden.test_app.main.menu.fleet_board.MiTgVehicleFleetBoard;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.sample.domain.TgOrgUnit5;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.sample.domain.TgVehicleMake;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.web.app.config.IWebUiBuilder;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.centre.api.EntityCentreConfig;
import ua.com.fielden.platform.web.centre.api.impl.EntityCentreBuilder;
import ua.com.fielden.platform.web.centre.api.insertion_points.InsertionPoints;
import ua.com.fielden.platform.web.centre.api.resultset.toolbar.impl.CentreToolbar;
import ua.com.fielden.platform.web.interfaces.ILayout.Device;
import ua.com.fielden.platform.web.view.master.EntityMaster;
import ua.com.fielden.platform.web.view.master.api.IMaster;
import ua.com.fielden.platform.web.view.master.api.actions.MasterActions;
import ua.com.fielden.platform.web.view.master.api.impl.SimpleMasterBuilder;

/// Web UI configuration of the Vehicle Fleet Board, a centre for [TgVehicle] that hides its EGI with `hideEgi()`.
///
/// Its alternative view, [TgVehicleFleetBoard], shows vehicles grouped by station.
/// A selected vehicle shows its properties with links, as a map popup does.
/// The links run the property actions of the hidden EGI.
/// The centre has many columns, and holds all vehicles on one page, as a map view does.
///
/// The masters of [TgVehicle], [TgVehicleModel], [TgVehicleMake] and [TgOrgUnit5] are registered here.
/// They provide the default actions of entity-typed columns.
///
public class TgVehicleFleetBoardWebUiConfig {

    public static final int PAGE_CAPACITY = 2000;

    public final EntityCentre<TgVehicle> centre;

    public static TgVehicleFleetBoardWebUiConfig register(final Injector injector, final IWebUiBuilder builder) {
        return new TgVehicleFleetBoardWebUiConfig(injector, builder);
    }

    private TgVehicleFleetBoardWebUiConfig(final Injector injector, final IWebUiBuilder builder) {
        centre = createCentre(injector);
        builder.register(centre);
        builder.register(new EntityMaster<>(
            TgVehicleFleetBoard.class,
            TgVehicleFleetBoardProducer.class,
            new TgVehicleFleetBoardMaster(),
            injector
        ));
        builder.register(createVehicleMaster(injector));
        builder.register(createVehicleModelMaster(injector));
        builder.register(createVehicleMakeMaster(injector));
        builder.register(createStationMaster(injector));
    }

    private EntityCentre<TgVehicle> createCentre(final Injector injector) {
        final String layout = mkGridForCentre(2, 3);
        final EntityCentreConfig<TgVehicle> ecc = EntityCentreBuilder.centreFor(TgVehicle.class)
            .addCrit("this").asMulti().autocompleter(TgVehicle.class).also()
            .addCrit("model").asMulti().autocompleter(TgVehicleModel.class).also()
            .addCrit("model.make").asMulti().autocompleter(TgVehicleMake.class).also()
            .addCrit("station").asMulti().autocompleter(TgOrgUnit5.class).also()
            .addCrit("active").asMulti().bool().also()
            .addCrit("leased").asMulti().bool()
            .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
            .setLayoutFor(Device.TABLET, Optional.empty(), layout)
            .setLayoutFor(Device.MOBILE, Optional.empty(), layout)
            .hideEgi()
            .setPageCapacity(PAGE_CAPACITY)
            .setMaxPageCapacity(PAGE_CAPACITY)
            .setVisibleRowsCount(30)
            // Entity-typed columns get default actions, which open the masters of their values.
            .addProp("this").order(1).asc().minWidth(100).also()
            // A custom property action.
            .addProp("desc").minWidth(200)
                .withAction(EDIT_ACTION.mkAction(TgVehicle.class)).also()
            .addProp("model").minWidth(80).also()
            .addProp("model.make").minWidth(80).also()
            // A property action group with a sub-action selected at runtime for each vehicle.
            .addProp("station").minWidth(160)
                .withMultiAction(multiAction(TgVehicleStationActionSelector.class)
                    .addAction(EDIT_ACTION.mkAction(
                        TgOrgUnit5.class,
                        (entity, context) -> t2(TgOrgUnit5.class, idOf(context.getCurrEntity(), "station"))
                    ))
                    .addAction(EDIT_ACTION.mkAction(
                        TgVehicle.class,
                        (entity, context) -> t2(TgVehicle.class, context.getCurrEntity().getId())
                    ))
                    .build()).also()
            .addProp("replacedBy").minWidth(80).also()
            .addProp("initDate").minWidth(100).also()
            .addProp("price").minWidth(80).also()
            .addProp("purchasePrice").minWidth(80).also()
            .addProp("lastMeterReading").minWidth(80).also()
            .addProp("active").minWidth(60).also()
            .addProp("leased").minWidth(60)
            .addInsertionPoint(
                action(TgVehicleFleetBoard.class)
                    .withContext(context().withSelectionCrit().build())
                    .icon("maps:directions-car")
                    .shortDesc("Fleet Board")
                    .longDesc("Vehicles grouped by station.")
                    .withNoParentCentreRefresh()
                    .build(),
                InsertionPoints.ALTERNATIVE_VIEW)
            // Switching back to the criteria, refreshing and help.
            .setToolbar(new CentreToolbar())
            .build();
        return new EntityCentre<>(MiTgVehicleFleetBoard.class, ecc, injector);
    }

    private static Long idOf(final AbstractEntity<?> entity, final String property) {
        final AbstractEntity<?> value = entity.get(property);
        return value == null ? null : value.getId();
    }

    private EntityMaster<TgVehicle> createVehicleMaster(final Injector injector) {
        final String layout = mkVarGridForMaster(640, 2, 2, 2, 2, 1, 2);
        final IMaster<TgVehicle> masterConfig = new SimpleMasterBuilder<TgVehicle>().forEntity(TgVehicle.class)
            .addProp("key").asSinglelineText().also()
            .addProp("desc").asSinglelineText().also()
            .addProp("model").asAutocompleter().also()
            .addProp("station").asAutocompleter().also()
            .addProp("replacedBy").asAutocompleter().also()
            .addProp("initDate").asDateTimePicker().also()
            .addProp("price").asMoney().also()
            .addProp("purchasePrice").asMoney().also()
            .addProp("lastMeterReading").asDecimal().also()
            .addProp("active").asCheckbox().also()
            .addProp("leased").asCheckbox().also()
            .addAction(MasterActions.REFRESH).shortDesc("Cancel").longDesc("Cancel action")
            .addAction(MasterActions.SAVE)
            .setActionBarLayoutFor(Device.DESKTOP, Optional.empty(), mkActionLayoutForMaster())
            .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
            .setLayoutFor(Device.TABLET, Optional.empty(), layout)
            .setLayoutFor(Device.MOBILE, Optional.empty(), layout)
            .done();
        return new EntityMaster<>(TgVehicle.class, masterConfig, injector);
    }

    private EntityMaster<TgVehicleModel> createVehicleModelMaster(final Injector injector) {
        final String layout = mkVarGridForMaster(640, 2, 1);
        final IMaster<TgVehicleModel> masterConfig = new SimpleMasterBuilder<TgVehicleModel>().forEntity(TgVehicleModel.class)
            .addProp("key").asSinglelineText().also()
            .addProp("desc").asSinglelineText().also()
            .addProp("make").asAutocompleter().also()
            .addAction(MasterActions.REFRESH).shortDesc("Cancel").longDesc("Cancel action")
            .addAction(MasterActions.SAVE)
            .setActionBarLayoutFor(Device.DESKTOP, Optional.empty(), mkActionLayoutForMaster())
            .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
            .setLayoutFor(Device.TABLET, Optional.empty(), layout)
            .setLayoutFor(Device.MOBILE, Optional.empty(), layout)
            .done();
        return new EntityMaster<>(TgVehicleModel.class, masterConfig, injector);
    }

    private EntityMaster<TgVehicleMake> createVehicleMakeMaster(final Injector injector) {
        final String layout = mkGridForMaster(640, 1, 2);
        final IMaster<TgVehicleMake> masterConfig = new SimpleMasterBuilder<TgVehicleMake>().forEntity(TgVehicleMake.class)
            .addProp("key").asSinglelineText().also()
            .addProp("desc").asSinglelineText().also()
            .addAction(MasterActions.REFRESH).shortDesc("Cancel").longDesc("Cancel action")
            .addAction(MasterActions.SAVE)
            .setActionBarLayoutFor(Device.DESKTOP, Optional.empty(), mkActionLayoutForMaster())
            .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
            .setLayoutFor(Device.TABLET, Optional.empty(), layout)
            .setLayoutFor(Device.MOBILE, Optional.empty(), layout)
            .done();
        return new EntityMaster<>(TgVehicleMake.class, masterConfig, injector);
    }

    private EntityMaster<TgOrgUnit5> createStationMaster(final Injector injector) {
        final String layout = mkVarGridForMaster(640, 2, 1);
        final IMaster<TgOrgUnit5> masterConfig = new SimpleMasterBuilder<TgOrgUnit5>().forEntity(TgOrgUnit5.class)
            .addProp("parent").asAutocompleter().also()
            .addProp("name").asSinglelineText().also()
            .addProp("fuelType").asAutocompleter().also()
            .addAction(MasterActions.REFRESH).shortDesc("Cancel").longDesc("Cancel action")
            .addAction(MasterActions.SAVE)
            .setActionBarLayoutFor(Device.DESKTOP, Optional.empty(), mkActionLayoutForMaster())
            .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
            .setLayoutFor(Device.TABLET, Optional.empty(), layout)
            .setLayoutFor(Device.MOBILE, Optional.empty(), layout)
            .done();
        return new EntityMaster<>(TgOrgUnit5.class, masterConfig, injector);
    }

}
