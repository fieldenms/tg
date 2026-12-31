package ua.com.fielden.platform.web.resources.webui.test_entities;

import jakarta.inject.Inject;
import ua.com.fielden.platform.entity.AbstractProducerForOpenEntityMasterAction;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.sample.domain.TgVehicleMake;

public class OpenTgVehicleMakeMasterActionProducer extends AbstractProducerForOpenEntityMasterAction<TgVehicleMake, OpenTgVehicleMakeMasterAction> {

    @Inject
    public OpenTgVehicleMakeMasterActionProducer(final EntityFactory factory, final ICompanionObjectFinder companionFinder) {
        super(factory, TgVehicleMake.class, OpenTgVehicleMakeMasterAction.class, companionFinder);
    }

}
