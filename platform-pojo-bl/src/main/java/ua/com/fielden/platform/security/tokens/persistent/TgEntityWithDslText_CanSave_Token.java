package ua.com.fielden.platform.security.tokens.persistent;

import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.Template;

/// A security token for entity [TgEntityWithDslText] to guard saving.
///
public class TgEntityWithDslText_CanSave_Token implements ISecurityToken {
    private static final String ENTITY_TITLE = TgEntityWithDslText.ENTITY_TITLE;
    public static final String TITLE = Template.SAVE.forTitle().formatted(ENTITY_TITLE);
    public static final String DESC = Template.SAVE.forDesc().formatted(ENTITY_TITLE);
}
