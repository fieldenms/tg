package ua.com.fielden.platform.sample.domain;

import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.utils.EntityUtils.fetch;

import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;

public interface ITgOrgUnit5 extends IEntityDao<TgOrgUnit5> {

    IFetchProvider<TgOrgUnit5> FETCH_PROVIDER = fetch(TgOrgUnit5.class).with(KEY, "parent", "name", "fuelType");

}
