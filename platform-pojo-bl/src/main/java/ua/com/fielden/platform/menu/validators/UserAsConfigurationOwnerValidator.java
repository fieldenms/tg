package ua.com.fielden.platform.menu.validators;

import static java.lang.String.format;
import static ua.com.fielden.platform.error.Result.failure;
import static ua.com.fielden.platform.error.Result.successful;

import java.lang.annotation.Annotation;
import java.util.Set;

import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.entity.validation.IBeforeChangeEventHandler;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.ui.config.EntityLocatorConfig;

/// A validator for property `owner` of entities that pertain to UI configurations, such as [EntityLocatorConfig], which rejects base users.
///
public class UserAsConfigurationOwnerValidator implements IBeforeChangeEventHandler<User> {

    public static final String ERR_USER_IS_A_BASE_USER = "User [%s] is a base user.";

    @Override
    public Result handle(final MetaProperty<User> property, final User newValue, final Set<Annotation> mutatorAnnotations) {
        return newValue.isBase() ? failure(format(ERR_USER_IS_A_BASE_USER, newValue)) : successful(newValue);
    }

}