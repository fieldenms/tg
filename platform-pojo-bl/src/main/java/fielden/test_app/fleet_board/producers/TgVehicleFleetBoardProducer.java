package fielden.test_app.fleet_board.producers;

import com.google.inject.Inject;

import fielden.test_app.fleet_board.TgVehicleFleetBoard;
import ua.com.fielden.platform.entity.DefaultEntityProducerWithContext;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;

/// A producer for new instances of [TgVehicleFleetBoard].
///
public class TgVehicleFleetBoardProducer extends DefaultEntityProducerWithContext<TgVehicleFleetBoard> {

    @Inject
    public TgVehicleFleetBoardProducer(final EntityFactory factory, final ICompanionObjectFinder coFinder) {
        super(factory, TgVehicleFleetBoard.class, coFinder);
    }

}
