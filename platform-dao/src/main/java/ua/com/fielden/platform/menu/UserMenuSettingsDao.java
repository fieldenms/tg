package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.types.either.Either;

import java.util.Optional;


/// A DAO for entity [UserMenuSettings].
///
@EntityType(UserMenuSettings.class)
public class UserMenuSettingsDao extends CommonEntityDao<UserMenuSettings> implements UserMenuSettingsCo {

    @Override
    protected IFetchProvider<UserMenuSettings> createFetchProvider() {
        return FETCH_PROVIDER;
    }

    @Override
    @SessionRequired
    public Either<Long, UserMenuSettings> save(final UserMenuSettings entity, final Optional<fetch<UserMenuSettings>> maybeFetch) {
        return super.save(entity, maybeFetch);
    }

    @Override
    @SessionRequired
    public boolean isClassicNavigation(final User user) {
        return findByKeyOptional(user).map(UserMenuSettings::isClassicNavigation).orElse(false);
    }

    @Override
    @SessionRequired
    public void saveNavigation(final User user, final boolean classicNavigation) {
        save(findByKeyAndFetchOptional(FETCH_PROVIDER.fetchModel(), user).orElseGet(() -> new_().setUser(user)).setClassicNavigation(classicNavigation), Optional.empty());
    }

    @Override
    @SessionRequired
    public int batchDelete(final EntityResultQueryModel<UserMenuSettings> model) {
        return defaultBatchDelete(model);
    }

}
