package fielden.test_app.fleet_board;

import static ua.com.fielden.platform.entity.NoKey.NO_KEY;

import ua.com.fielden.platform.entity.AbstractFunctionalEntityWithCentreContext;
import ua.com.fielden.platform.entity.NoKey;
import ua.com.fielden.platform.entity.annotation.CompanionObject;
import ua.com.fielden.platform.entity.annotation.EntityTitle;
import ua.com.fielden.platform.entity.annotation.KeyType;

/// The alternative view of the Vehicle Fleet Board centre, which shows vehicles grouped by station.
/// The centre hides its EGI with `hideEgi()`.
/// The view runs the property actions of the hidden EGI, as map popups do.
///
@KeyType(NoKey.class)
@EntityTitle("Vehicle Fleet Board")
@CompanionObject(ITgVehicleFleetBoard.class)
public class TgVehicleFleetBoard extends AbstractFunctionalEntityWithCentreContext<NoKey> {

    public TgVehicleFleetBoard() {
        setKey(NO_KEY);
    }

}
