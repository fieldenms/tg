package ua.com.fielden.platform.sample.domain;

import static ua.com.fielden.platform.entity.AbstractEntity.DESC;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.utils.EntityUtils.fetch;

import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;

public interface ITgVehicleMake extends IEntityDao<TgVehicleMake> {

    IFetchProvider<TgVehicleMake> FETCH_PROVIDER = fetch(TgVehicleMake.class).with(KEY, DESC);

}
