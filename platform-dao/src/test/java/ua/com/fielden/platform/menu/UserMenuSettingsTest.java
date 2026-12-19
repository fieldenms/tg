package ua.com.fielden.platform.menu;

import org.junit.Before;
import org.junit.Test;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.dao.QueryExecutionModel.from;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.menu.MenuSection.STRIP;
import static ua.com.fielden.platform.menu.MenuSection.group;
import static ua.com.fielden.platform.menu.MenuSection.module;

/// A test case for saving and reading the settings of users for the main menu.
///
/// Each test changes the settings of `user`, while `otherUser` has settings of its own, which should never be affected.
///
public class UserMenuSettingsTest extends AbstractDaoTestCase {

    private static final String USER = "MENU_USER", OTHER_USER = "OTHER_MENU_USER";

    private final UserMenuSettingsCo co$Settings = co$(UserMenuSettings.class);
    private final UserMenuSectionCo co$Section = co$(UserMenuSection.class);
    private final UserFavouriteMenuItemCo co$Favourite = co$(UserFavouriteMenuItem.class);

    private User user;
    private User otherUser;

    @Before
    public void findUsers() {
        user = co(User.class).findByKey(USER);
        otherUser = co(User.class).findByKey(OTHER_USER);
    }

    ////////////////////////////////// Navigation //////////////////////////////////

    @Test
    public void new_navigation_is_the_default() {
        assertThat(co$Settings.isClassicNavigation(user)).isFalse();
    }

    @Test
    public void choice_of_navigation_is_saved_for_the_user() {
        co$Settings.saveNavigation(user, true);
        assertThat(co$Settings.isClassicNavigation(user)).isTrue();

        co$Settings.saveNavigation(otherUser, false);
        assertThat(co$Settings.isClassicNavigation(user)).isTrue();
        assertThat(co$Settings.isClassicNavigation(otherUser)).isFalse();

        co$Settings.saveNavigation(user, false);
        assertThat(co$Settings.isClassicNavigation(user)).isFalse();
    }

    ////////////////////////////////// Sections //////////////////////////////////

    @Test
    public void order_is_saved_per_section() {
        assertThat(co$Section.findSections(user)).isEmpty();

        co$Section.saveOrder(user, STRIP, List.of("Work", "Assets, Fleet & Facilities"));
        co$Section.saveOrder(user, module("Work"), List.of("Administration", "MiWorkOrder"));
        co$Section.saveOrder(user, group("Work", "Administration"), List.of("MiRepair", "MiFault"));

        assertThat(orderOf(user, STRIP)).containsExactly("Work", "Assets, Fleet & Facilities");
        assertThat(orderOf(user, module("Work"))).containsExactly("Administration", "MiWorkOrder");
        assertThat(orderOf(user, group("Work", "Administration"))).containsExactly("MiRepair", "MiFault");
        assertThat(orderOf(otherUser, STRIP)).containsExactly("Other");
    }

    @Test
    public void saving_an_order_replaces_the_previous_one() {
        co$Section.saveOrder(user, STRIP, List.of("Work", "Assets"));
        co$Section.saveOrder(user, STRIP, List.of("Assets", "Work"));

        assertThat(orderOf(user, STRIP)).containsExactly("Assets", "Work");
    }

    @Test
    public void titles_with_commas_and_repeated_spaces_identify_sections() {
        final var section = group("Assets, Fleet  & Facilities", "Makes,  Models");
        co$Section.saveOrder(user, section, List.of("MiModel"));

        assertThat(orderOf(user, section)).containsExactly("MiModel");
    }

    @Test
    public void resetting_a_module_resets_its_groups_and_nothing_else() {
        final var others = List.of(STRIP, module("Work Orders"), group("Work Orders", "Administration"), group("Assets", "Work"));
        others.forEach(section -> co$Section.saveOrder(user, section, List.of("MiOther")));
        co$Section.saveOrder(user, module("Work"), List.of("MiWorkOrder"));
        co$Section.saveOrder(user, group("Work", "Administration"), List.of("MiFault"));
        co$Section.saveOrder(otherUser, module("Work"), List.of("MiWorkOrder"));

        co$Section.resetOrder(user, module("Work"));

        assertThat(co$Section.findSections(user)).containsOnlyKeys(others.stream().map(MenuSection::toString).toList());
        assertThat(orderOf(otherUser, module("Work"))).containsExactly("MiWorkOrder");
    }

    @Test
    public void resetting_the_strip_resets_only_the_strip() {
        co$Section.saveOrder(user, STRIP, List.of("Work"));
        co$Section.saveOrder(user, module("Work"), List.of("MiWorkOrder"));

        co$Section.resetOrder(user, STRIP);

        assertThat(co$Section.findSections(user)).containsOnlyKeys("Work");
    }

    @Test
    public void groups_are_collapsed_and_ordered_independently() {
        final var group = group("Work", "Administration");
        co$Section.saveCollapsed(user, group, true);
        co$Section.saveOrder(user, group, List.of("MiFault"));
        assertThat(co$Section.findSections(user).get(group.toString()).isCollapsed()).isTrue();
        assertThat(orderOf(user, group)).containsExactly("MiFault");

        co$Section.resetOrder(user, module("Work"));
        assertThat(co$Section.findSections(user).get(group.toString()).isCollapsed()).isTrue();
        assertThat(orderOf(user, group)).isEmpty();

        // Nothing is stored for a group with the default settings.
        co$Section.saveCollapsed(user, group, false);
        assertThat(co$Section.findSections(user)).isEmpty();
        co$Section.saveCollapsed(user, group, false);
        assertThat(co$Section.findSections(user)).isEmpty();
    }

    ////////////////////////////////// Favourites //////////////////////////////////

    @Test
    public void favourites_are_kept_in_the_order_of_addition() {
        List.of("MiC", "MiA", "MiB", "MiA").forEach(menuItem -> co$Favourite.addFavourite(user, menuItem));

        assertThat(co$Favourite.findFavourites(user)).containsExactly("MiC", "MiA", "MiB");
        assertThat(co$Favourite.findFavourites(otherUser)).containsExactly("MiA", "MiOther");
    }

    @Test
    public void favourite_added_after_removals_goes_last() {
        List.of("MiA", "MiB", "MiC").forEach(menuItem -> co$Favourite.addFavourite(user, menuItem));
        co$Favourite.removeFavourite(user, "MiA");
        co$Favourite.removeFavourite(user, "MiB");
        co$Favourite.removeFavourite(user, "MiB");
        co$Favourite.addFavourite(user, "MiA");

        assertThat(co$Favourite.findFavourites(user)).containsExactly("MiC", "MiA");
        assertThat(co$Favourite.findFavourites(otherUser)).containsExactly("MiA", "MiOther");
    }

    @Test
    public void reordering_some_favourites_leaves_the_others_in_their_places() {
        List.of("MiA", "MiB", "MiC", "MiD").forEach(menuItem -> co$Favourite.addFavourite(user, menuItem));

        // Item `MiUnknown` is not a favourite, and does not become one.
        co$Favourite.reorderFavourites(user, List.of("MiD", "MiUnknown", "MiA"));

        assertThat(co$Favourite.findFavourites(user)).containsExactly("MiD", "MiB", "MiC", "MiA");
        assertThat(co$Favourite.findFavourites(otherUser)).containsExactly("MiA", "MiOther");
    }

    @Test
    public void favourites_are_seeded_only_for_a_user_without_any() {
        assertThat(co$Favourite.seedFavourites(user, List.of("MiB", "MiA", "MiB"))).isTrue();
        assertThat(co$Favourite.findFavourites(user)).containsExactly("MiB", "MiA");

        assertThat(co$Favourite.seedFavourites(user, List.of("MiC"))).isFalse();
        assertThat(co$Favourite.findFavourites(user)).containsExactly("MiB", "MiA");

        assertThat(co$Favourite.seedFavourites(otherUser, List.of("MiC"))).isFalse();
        assertThat(co$Favourite.findFavourites(otherUser)).containsExactly("MiA", "MiOther");
    }

    ////////////////////////////////// Users //////////////////////////////////

    @Test
    public void menu_settings_are_deleted_together_with_their_user() {
        co$Settings.saveNavigation(user, true);
        co$Section.saveOrder(user, STRIP, List.of("Work"));
        co$Favourite.addFavourite(user, "MiA");

        final IUser co$User = co$(User.class);
        co$User.batchDelete(Set.of(user.getId()));

        assertThat(co$User.findByKeyOptional(USER)).isEmpty();
        // What remains belongs to the other user.
        assertThat(co(UserMenuSettings.class).getAllEntities(from(select(UserMenuSettings.class).model()).model())).extracting(UserMenuSettings::getUser).containsExactly(otherUser);
        assertThat(co(UserMenuSection.class).getAllEntities(from(select(UserMenuSection.class).model()).model())).extracting(UserMenuSection::getUser).containsExactly(otherUser);
        assertThat(co(UserFavouriteMenuItem.class).getAllEntities(from(select(UserFavouriteMenuItem.class).model()).model())).extracting(UserFavouriteMenuItem::getUser).containsExactly(otherUser, otherUser);
    }

    private List<String> orderOf(final User user, final MenuSection section) {
        return co$Section.findSections(user).get(section.toString()).entryKeys();
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();
        save(new_(User.class, USER).setBase(true).setEmail("menu@unit-test.software").setActive(true));
        final var other = save(new_(User.class, OTHER_USER).setBase(true).setEmail("other@unit-test.software").setActive(true));
        co$Settings.saveNavigation(other, true);
        co$Section.saveOrder(other, STRIP, List.of("Other"));
        co$Favourite.addFavourite(other, "MiA");
        co$Favourite.addFavourite(other, "MiOther");
    }

}
