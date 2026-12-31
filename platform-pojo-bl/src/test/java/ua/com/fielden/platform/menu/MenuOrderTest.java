package ua.com.fielden.platform.menu;

import org.junit.Test;
import ua.com.fielden.platform.error.Result;

import java.util.List;

import static java.util.function.Function.identity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ua.com.fielden.platform.menu.MenuOrder.rearrange;
import static ua.com.fielden.platform.menu.MenuOrder.reconcile;
import static ua.com.fielden.platform.menu.MenuSection.ERR_GROUP_WITHOUT_MODULE;
import static ua.com.fielden.platform.menu.MenuSection.section;

/// Tests how the order of menu entries chosen by a user is reconciled with the entries that there are, and how sections of a menu are identified.
///
public class MenuOrderTest {

    @Test
    public void entries_follow_the_saved_order() {
        assertThat(reconcile(List.of("a", "b", "c"), identity(), List.of("c", "a", "b"))).containsExactly("c", "a", "b");
    }

    @Test
    public void entries_have_the_default_order_if_there_is_no_saved_order() {
        assertThat(reconcile(List.of("a", "b", "c"), identity(), List.of())).containsExactly("a", "b", "c");
    }

    @Test
    public void new_entries_go_last_in_the_default_order() {
        assertThat(reconcile(List.of("a", "new2", "new1", "b"), identity(), List.of("b", "a"))).containsExactly("b", "a", "new2", "new1");
    }

    @Test
    public void entries_that_are_no_longer_there_are_ignored() {
        assertThat(reconcile(List.of("a", "b"), identity(), List.of("gone", "b", "gone too", "a"))).containsExactly("b", "a");
    }

    @Test
    public void entries_with_the_same_key_stay_together_in_their_relative_order() {
        record Entry(String key, int number) {}

        assertThat(reconcile(List.of(new Entry("a", 1), new Entry("b", 1), new Entry("a", 2)), Entry::key, List.of("b", "a")))
                .containsExactly(new Entry("b", 1), new Entry("a", 1), new Entry("a", 2));
    }

    @Test
    public void rearranging_all_entries_results_in_the_new_order() {
        assertThat(rearrange(List.of("a", "b", "c"), List.of("c", "a", "b"))).containsExactly("c", "a", "b");
    }

    @Test
    public void rearranging_some_entries_leaves_the_others_in_their_places() {
        assertThat(rearrange(List.of("a", "desktop1", "b", "c", "desktop2"), List.of("c", "a", "b"))).containsExactly("c", "desktop1", "a", "b", "desktop2");
        assertThat(rearrange(List.of("a", "b"), List.of())).containsExactly("a", "b");
    }

    @Test
    public void repeated_entries_of_the_new_order_are_taken_once() {
        assertThat(rearrange(List.of("a", "b", "c"), List.of("c", "c", "a", "b"))).containsExactly("c", "a", "b");
    }

    @Test
    public void sections_are_identified_by_titles() {
        assertThat(section(null, null)).isEqualTo(MenuSection.STRIP);
        assertThat(section("", "")).isEqualTo(MenuSection.STRIP);
        assertThat(section("Work", null)).isEqualTo(MenuSection.module("Work"));
        assertThat(section("Work", "Administration")).isEqualTo(MenuSection.group("Work", "Administration"));

        assertThat(List.of(MenuSection.STRIP, MenuSection.module("Work"), MenuSection.group("Work", "Administration"))).extracting(MenuSection::toString)
                .containsExactly("*", "Work", "Work > Administration");
    }

    @Test
    public void group_cannot_be_identified_without_its_module() {
        assertThatThrownBy(() -> section(null, "Administration")).isInstanceOf(Result.class).hasMessage(ERR_GROUP_WITHOUT_MODULE.formatted("Administration"));
    }

}
