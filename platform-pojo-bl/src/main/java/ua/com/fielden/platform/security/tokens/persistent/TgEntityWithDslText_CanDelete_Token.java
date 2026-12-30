package ua.com.fielden.platform.security.tokens.persistent;

import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.Template;

/// A security token for entity [TgEntityWithDslText] to guard deletion.
///
public class TgEntityWithDslText_CanDelete_Token implements ISecurityToken {
    private static final String ENTITY_TITLE = TgEntityWithDslText.ENTITY_TITLE;
    public static final String TITLE = Template.DELETE.forTitle().formatted(ENTITY_TITLE);
    public static final String DESC = Template.DELETE.forDesc().formatted(ENTITY_TITLE);
}
