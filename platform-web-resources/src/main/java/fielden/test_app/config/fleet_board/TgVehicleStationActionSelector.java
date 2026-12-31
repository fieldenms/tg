package fielden.test_app.config.fleet_board;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.api.actions.multi.IEntityMultiActionSelector;

/// Selects the action of the station column in the Vehicle Fleet Board.
/// For an active vehicle, the station link opens its station (action 0).
/// For an inactive vehicle, it opens the vehicle itself (action 1), where it can be reactivated.
///
public class TgVehicleStationActionSelector implements IEntityMultiActionSelector {

    public static final int EDIT_STATION = 0, EDIT_VEHICLE = 1;

    @Override
    public int getActionFor(final AbstractEntity<?> entity) {
        return Boolean.TRUE.equals(entity.get("active")) ? EDIT_STATION : EDIT_VEHICLE;
    }

}
