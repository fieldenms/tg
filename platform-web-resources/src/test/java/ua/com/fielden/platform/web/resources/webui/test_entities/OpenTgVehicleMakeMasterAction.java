package ua.com.fielden.platform.web.resources.webui.test_entities;

import ua.com.fielden.platform.entity.AbstractFunctionalEntityToOpenCompoundMaster;
import ua.com.fielden.platform.entity.annotation.CompanionObject;
import ua.com.fielden.platform.entity.annotation.KeyType;
import ua.com.fielden.platform.sample.domain.TgVehicleMake;

/// Opens a compound master, where [TgVehicleMake] has no master of its own that is registered, and opening is not guarded by a token.
///
@KeyType(TgVehicleMake.class)
@CompanionObject(OpenTgVehicleMakeMasterActionCo.class)
public class OpenTgVehicleMakeMasterAction extends AbstractFunctionalEntityToOpenCompoundMaster<TgVehicleMake> {}
