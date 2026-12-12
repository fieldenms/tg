package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.types.either.Either;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static ua.com.fielden.platform.dao.QueryExecutionModel.from;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.orderBy;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.menu.UserFavouriteMenuItem.ORDINAL;
import static ua.com.fielden.platform.menu.UserFavouriteMenuItem.USER;

/// A DAO for entity [UserFavouriteMenuItem].
///
@EntityType(UserFavouriteMenuItem.class)
public class UserFavouriteMenuItemDao extends CommonEntityDao<UserFavouriteMenuItem> implements UserFavouriteMenuItemCo {

    @Override
    protected IFetchProvider<UserFavouriteMenuItem> createFetchProvider() {
        return FETCH_PROVIDER;
    }

    @Override
    @SessionRequired
    public Either<Long, UserFavouriteMenuItem> save(final UserFavouriteMenuItem entity, final Optional<fetch<UserFavouriteMenuItem>> maybeFetch) {
        return super.save(entity, maybeFetch);
    }

    @Override
    @SessionRequired
    public List<String> findFavourites(final User user) {
        return findEntities(user).stream().map(UserFavouriteMenuItem::getMenuItem).toList();
    }

    /// Finds the favourites of `user` in their order.
    /// Ordinals may be equal if favourites were added concurrently, in which case the one added first goes first.
    ///
    private List<UserFavouriteMenuItem> findEntities(final User user) {
        return getAllEntities(from(select(UserFavouriteMenuItem.class).where().prop(USER).eq().val(user).model())
                                      .with(FETCH_PROVIDER.fetchModel())
                                      .with(orderBy().prop(ORDINAL).asc().prop(ID).asc().model())
                                      .model());
    }

    @Override
    @SessionRequired
    public void addFavourite(final User user, final String menuItem) {
        final var favourites = findEntities(user);
        if (favourites.stream().noneMatch(favourite -> favourite.getMenuItem().equals(menuItem))) {
            saveNew(user, menuItem, favourites.isEmpty() ? 0 : favourites.getLast().getOrdinal() + 1);
        }
    }

    @Override
    @SessionRequired
    public void removeFavourite(final User user, final String menuItem) {
        findByKeyOptional(user, menuItem).ifPresent(this::defaultDelete);
    }

    @Override
    @SessionRequired
    public void reorderFavourites(final User user, final List<String> menuItems) {
        final Map<String, UserFavouriteMenuItem> favourites = findEntities(user).stream().collect(toMap(UserFavouriteMenuItem::getMenuItem, identity(), (first, _) -> first, LinkedHashMap::new));
        final var order = MenuOrder.rearrange(List.copyOf(favourites.keySet()), menuItems.stream().filter(favourites::containsKey).toList());
        for (int ordinal = 0; ordinal < order.size(); ordinal++) {
            final var favourite = favourites.get(order.get(ordinal)).setOrdinal(ordinal);
            if (favourite.isDirty()) {
                save(favourite, Optional.empty());
            }
        }
    }

    @Override
    @SessionRequired
    public boolean seedFavourites(final User user, final List<String> menuItems) {
        if (menuItems.isEmpty() || !findEntities(user).isEmpty()) {
            return false;
        }
        int ordinal = 0;
        for (final String menuItem : new LinkedHashSet<>(menuItems)) {
            saveNew(user, menuItem, ordinal++);
        }
        return true;
    }

    private void saveNew(final User user, final String menuItem, final int ordinal) {
        save(new_().setUser(user).setMenuItem(menuItem).setOrdinal(ordinal), Optional.empty());
    }

    @Override
    @SessionRequired
    public int batchDelete(final EntityResultQueryModel<UserFavouriteMenuItem> model) {
        return defaultBatchDelete(model);
    }

}
