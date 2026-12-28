package ua.com.fielden.platform.sample.domain;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.security.Authorise;
import ua.com.fielden.platform.security.tokens.persistent.TgEntityWithDslText_CanDelete_Token;
import ua.com.fielden.platform.security.tokens.persistent.TgEntityWithDslText_CanSave_Token;

import java.util.Collection;

@EntityType(TgEntityWithDslText.class)
public class TgEntityWithDslTextDao extends CommonEntityDao<TgEntityWithDslText> implements TgEntityWithDslTextCo {

    @Override
    @SessionRequired
    @Authorise(TgEntityWithDslText_CanSave_Token.class)
    public TgEntityWithDslText save(final TgEntityWithDslText entity) {
        return super.save(entity);
    }

    @Override
    @SessionRequired
    @Authorise(TgEntityWithDslText_CanDelete_Token.class)
    public int batchDelete(final Collection<Long> entitiesIds) {
        return defaultBatchDelete(entitiesIds);
    }

    @Override
    protected IFetchProvider<TgEntityWithDslText> createFetchProvider() {
        return FETCH_PROVIDER;
    }

}
