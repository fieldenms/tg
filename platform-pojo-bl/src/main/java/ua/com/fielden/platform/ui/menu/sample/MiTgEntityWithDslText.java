package ua.com.fielden.platform.ui.menu.sample;

import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;

/// Main menu item representing an entity centre for [TgEntityWithDslText].
///
@EntityType(TgEntityWithDslText.class)
public class MiTgEntityWithDslText extends MiWithConfigurationSupport<TgEntityWithDslText> {
}
