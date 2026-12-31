package fielden.test_app.main.menu.fleet_board;

import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;

/// Main menu item representing the Vehicle Fleet Board, an entity centre for [TgVehicle] that hides its EGI.
///
@EntityType(TgVehicle.class)
public class MiTgVehicleFleetBoard extends MiWithConfigurationSupport<TgVehicle> {

}
