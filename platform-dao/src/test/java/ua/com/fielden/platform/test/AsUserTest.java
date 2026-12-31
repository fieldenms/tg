package ua.com.fielden.platform.test;

import org.junit.Test;
import ua.com.fielden.platform.security.exceptions.SecurityException;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

/// A test case for running a part of a test as another user, see [AbstractDomainDrivenTestCase#asUser(String, Runnable)].
///
public class AsUserTest extends AbstractDaoTestCase {

    private static final String
            USER_1 = "USER_1",
            USER_2 = "USER_2";

    /// The names of the current users in the order in which actions were run.
    ///
    private final List<String> usersOfActions = new ArrayList<>();

    @Test
    public void action_is_run_as_the_specified_user_and_then_the_current_user_is_restored() {
        final var currentUser = getUser();
        assertEquals(UNIT_TEST_USER, currentUser.getKey());

        asUser(USER_1, this::recordUser);

        assertEquals(List.of(USER_1), usersOfActions);
        assertSame(currentUser, getUser());
    }

    @Test
    public void current_user_is_restored_if_the_action_fails() {
        final var currentUser = getUser();
        final var failure = new IllegalStateException("The action failed.");

        final var thrown = assertThrows(IllegalStateException.class, () -> asUser(USER_1, () -> { throw failure; }));

        assertSame(failure, thrown);
        assertSame(currentUser, getUser());
    }

    @Test
    public void nested_actions_restore_the_user_of_the_outer_action() {
        final var currentUser = getUser();

        asUser(USER_1, () -> {
            asUser(USER_2, this::recordUser);
            recordUser();
        });

        assertEquals(List.of(USER_2, USER_1), usersOfActions);
        assertSame(currentUser, getUser());
    }

    @Test
    public void action_is_not_run_if_there_is_no_such_user() {
        final var currentUser = getUser();

        assertThrows(SecurityException.class, () -> asUser("UNKNOWN_USER", this::recordUser));

        assertEquals(List.of(), usersOfActions);
        assertSame(currentUser, getUser());
    }

    private void recordUser() {
        usersOfActions.add(getUser().getKey());
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        for (final var username : List.of(USER_1, USER_2)) {
            save(new_(User.class, username).setBase(true).setEmail(username + "@unit-test.software").setActive(true));
        }
    }

}
