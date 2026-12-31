package ua.com.fielden.platform.sample.domain;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;

@EntityType(TgOrgUnit5.class)
public class TgOrgUnit5Dao extends CommonEntityDao<TgOrgUnit5> implements ITgOrgUnit5 {

    @Override
    protected IFetchProvider<TgOrgUnit5> createFetchProvider() {
        return FETCH_PROVIDER;
    }

}