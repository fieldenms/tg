package ua.com.fielden.platform.sample.domain.definers;

import ua.com.fielden.platform.entity.meta.IAfterChangeEventHandler;
import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;

import java.util.stream.Stream;

/// Makes the text of [TgEntityWithDslText] read-only if the entity is locked.
///
public class TgEntityWithDslTextLockedDefiner implements IAfterChangeEventHandler<Boolean> {

    @Override
    public void handle(final MetaProperty<Boolean> property, final Boolean locked) {
        final TgEntityWithDslText entity = property.getEntity();
        Stream.of("expression", "condition").forEach(name -> entity.getProperty(name).setEditable(!locked));
    }

}
