package ua.com.fielden.platform.web.resources.test;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.query.IFilter;
import ua.com.fielden.platform.entity.query.model.ConditionModel;
import ua.com.fielden.platform.sample.domain.TgCentreDiffSerialisationPersistentChild;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;

import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.cond;
import static ua.com.fielden.platform.reflection.asm.impl.DynamicEntityClassLoader.getOriginalType;

/// The data filter of [WebResourcesWithDataFilterTestCaseConfiguration].
/// It hides [TgCentreDiffSerialisationPersistentChild] and [TgEntityWithDslText] with key [#HIDDEN_KEY] from every user.
///
public class WebResourcesTestDataFilter implements IFilter {

    public static final String HIDDEN_KEY = "FILTERED";

    @Override
    public <T extends AbstractEntity<?>> ConditionModel enhance(final Class<T> entityType, final String typeAlias, final String username) {
        final Class<T> originalType = getOriginalType(entityType);
        if (originalType == TgCentreDiffSerialisationPersistentChild.class || originalType == TgEntityWithDslText.class) {
            final String prefix = typeAlias != null ? typeAlias + "." : "";
            return cond().prop(prefix + KEY).ne().val(HIDDEN_KEY).model();
        }
        return null;
    }

}
