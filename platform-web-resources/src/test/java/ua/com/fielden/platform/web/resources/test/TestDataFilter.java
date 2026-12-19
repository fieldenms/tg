package ua.com.fielden.platform.web.resources.test;

import jakarta.inject.Singleton;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.query.IFilter;
import ua.com.fielden.platform.entity.query.model.ConditionModel;
import ua.com.fielden.platform.security.user.UserRole;

import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.cond;
import static ua.com.fielden.platform.reflection.asm.impl.DynamicEntityClassLoader.getOriginalType;

/// Hides the user role with key [#HIDDEN_ROLE] from everyone.
///
@Singleton
public class TestDataFilter implements IFilter {

    public static final String HIDDEN_ROLE = "HIDDEN_ROLE";

    @Override
    public <ET extends AbstractEntity<?>> ConditionModel enhance(final Class<ET> entityType, final String typeAlias, final String username) {
        if (!UserRole.class.equals(getOriginalType(entityType))) {
            return null;
        }
        final String prefix = typeAlias == null ? "" : typeAlias + ".";
        return cond().prop(prefix + KEY).ne().val(HIDDEN_ROLE).model();
    }

}
