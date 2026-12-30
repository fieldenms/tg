package ua.com.fielden.platform.security.tokens.open_simple_master;

import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.Template;

/// A security token for entity [TgEntityWithDslText] to guard opening of its master.
///
public class TgEntityWithDslTextMaster_CanOpen_Token implements ISecurityToken {
    private static final String ENTITY_TITLE = TgEntityWithDslText.ENTITY_TITLE + " Master";
    public static final String TITLE = Template.MASTER_OPEN.forTitle().formatted(ENTITY_TITLE);
    public static final String DESC = Template.MASTER_OPEN.forDesc().formatted(ENTITY_TITLE);
}
