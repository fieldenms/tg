package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.types.either.Either;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toUnmodifiableMap;
import static ua.com.fielden.platform.dao.QueryExecutionModel.from;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.menu.UserMenuSection.USER;

/// A DAO for entity [UserMenuSection].
///
@EntityType(UserMenuSection.class)
public class UserMenuSectionDao extends CommonEntityDao<UserMenuSection> implements UserMenuSectionCo {

    @Override
    protected IFetchProvider<UserMenuSection> createFetchProvider() {
        return FETCH_PROVIDER;
    }

    @Override
    @SessionRequired
    public Either<Long, UserMenuSection> save(final UserMenuSection entity, final Optional<fetch<UserMenuSection>> maybeFetch) {
        return super.save(entity, maybeFetch);
    }

    @Override
    @SessionRequired
    public Map<String, UserMenuSection> findSections(final User user) {
        return getAllEntities(from(select(UserMenuSection.class).where().prop(USER).eq().val(user).model()).with(FETCH_PROVIDER.fetchModel()).model()).stream()
                .collect(toUnmodifiableMap(UserMenuSection::getSection, identity()));
    }

    @Override
    @SessionRequired
    public void saveOrder(final User user, final MenuSection section, final List<String> entryKeys) {
        saveOrDelete(findOrNew(user, section).setEntryKeys(entryKeys));
    }

    @Override
    @SessionRequired
    public void resetOrder(final User user, final MenuSection section) {
        findSections(user).values().stream()
                .filter(it -> it.getSection().equals(section.toString()) || section.maybeGroupPrefix().filter(it.getSection()::startsWith).isPresent())
                .forEach(it -> saveOrDelete(it.setEntryKeys(List.of())));
    }

    @Override
    @SessionRequired
    public void saveCollapsed(final User user, final MenuSection group, final boolean collapsed) {
        saveOrDelete(findOrNew(user, group).setCollapsed(collapsed));
    }

    private UserMenuSection findOrNew(final User user, final MenuSection section) {
        return findByKeyAndFetchOptional(FETCH_PROVIDER.fetchModel(), user, section.toString()).orElseGet(() -> new_().setUser(user).setSection(section.toString()));
    }

    /// Saves `entity`, unless it has only the default settings, in which case there should be no record.
    ///
    private void saveOrDelete(final UserMenuSection entity) {
        if (entity.getEntryOrder() != null || entity.isCollapsed()) {
            save(entity, Optional.empty());
        } else if (entity.isPersisted()) {
            // By ID, as an entity with changes cannot be deleted.
            defaultBatchDelete(List.of(entity.getId()));
        }
    }

    @Override
    @SessionRequired
    public int batchDelete(final EntityResultQueryModel<UserMenuSection> model) {
        return defaultBatchDelete(model);
    }

}
