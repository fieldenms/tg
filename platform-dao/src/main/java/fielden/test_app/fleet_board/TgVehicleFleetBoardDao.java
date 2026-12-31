package fielden.test_app.fleet_board;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.entity.annotation.EntityType;

/// DAO implementation for companion object [ITgVehicleFleetBoard].
///
@EntityType(TgVehicleFleetBoard.class)
public class TgVehicleFleetBoardDao extends CommonEntityDao<TgVehicleFleetBoard> implements ITgVehicleFleetBoard {
}
