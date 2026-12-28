package ua.com.fielden.platform.web.resources.test;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.query.IFilter;
import ua.com.fielden.platform.entity.query.model.ConditionModel;
import ua.com.fielden.platform.sample.domain.TgCentreDiffSerialisationPersistentChild;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.sample.domain.TgWebApiEntity;

import java.util.Set;

import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.cond;
import static ua.com.fielden.platform.reflection.asm.impl.DynamicEntityClassLoader.getOriginalType;

/// The data filter of [WebResourcesWithDataFilterTestCaseConfiguration].
/// It hides entities of types [#FILTERED_TYPES] with key [#HIDDEN_KEY] from every user.
///
public class WebResourcesTestDataFilter implements IFilter {

    public static final String HIDDEN_KEY = "FILTERED";

    public static final Set<Class<? extends AbstractEntity<?>>> FILTERED_TYPES = Set.of(
            TgCentreDiffSerialisationPersistentChild.class,
            TgWebApiEntity.class,
            TgVehicleModel.class);

    @Override
    public <T extends AbstractEntity<?>> ConditionModel enhance(final Class<T> entityType, final String typeAlias, final String username) {
        if (FILTERED_TYPES.contains(getOriginalType(entityType))) {
            final String prefix = typeAlias != null ? typeAlias + "." : "";
            return cond().prop(prefix + KEY).ne().val(HIDDEN_KEY).model();
        }
        return null;
    }

}
