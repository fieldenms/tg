package ua.com.fielden.platform.sample.domain;

import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;

import static ua.com.fielden.platform.utils.EntityUtils.fetch;

/// Companion object for entity [TgEntityWithDslText].
///
public interface TgEntityWithDslTextCo extends IEntityDao<TgEntityWithDslText> {

    IFetchProvider<TgEntityWithDslText> FETCH_PROVIDER = fetch(TgEntityWithDslText.class).with(
            "key", "desc", "expression", "condition", "forFuelUsage", "locked", "parent", "parent.forFuelUsage");

}
