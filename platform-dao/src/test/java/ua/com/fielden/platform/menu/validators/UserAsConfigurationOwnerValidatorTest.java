package ua.com.fielden.platform.menu.validators;

import org.junit.Test;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.ui.config.EntityLocatorConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static ua.com.fielden.platform.menu.validators.UserAsConfigurationOwnerValidator.ERR_USER_IS_A_BASE_USER;

/// A test case for [UserAsConfigurationOwnerValidator], which is assigned to [EntityLocatorConfig#owner].
///
public class UserAsConfigurationOwnerValidatorTest extends AbstractDaoTestCase {

    @Test
    public void base_user_cannot_own_a_configuration() {
        final User baseUser = co$(User.class).findByKey("USER_1");
        final EntityLocatorConfig config = new_(EntityLocatorConfig.class);

        config.setOwner(baseUser);

        final var mpOwner = config.getProperty("owner");
        assertFalse(mpOwner.isValid());
        assertEquals(ERR_USER_IS_A_BASE_USER.formatted(baseUser), mpOwner.getFirstFailure().getMessage());
    }

    @Test
    public void user_based_on_a_base_user_can_own_a_configuration() {
        final User user = co$(User.class).findByKey("USER_2");
        assertFalse(user.isBase());
        final EntityLocatorConfig config = new_(EntityLocatorConfig.class);

        config.setOwner(user);

        assertTrue(config.getProperty("owner").isValid());
        assertEquals(user, config.getOwner());
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();
        final User user1 = save(new_(User.class, "USER_1").setBase(true).setActive(true).setEmail("user1@mail"));
        save(new_(User.class, "USER_2").setBase(false).setActive(true).setEmail("user2@mail").setBasedOnUser(user1));
    }

}
