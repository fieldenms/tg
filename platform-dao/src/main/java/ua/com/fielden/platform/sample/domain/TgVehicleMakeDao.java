package ua.com.fielden.platform.sample.domain;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;

@EntityType(TgVehicleMake.class)
public class TgVehicleMakeDao extends CommonEntityDao<TgVehicleMake> implements ITgVehicleMake {

    @Override
    protected IFetchProvider<TgVehicleMake> createFetchProvider() {
        return FETCH_PROVIDER;
    }

}
