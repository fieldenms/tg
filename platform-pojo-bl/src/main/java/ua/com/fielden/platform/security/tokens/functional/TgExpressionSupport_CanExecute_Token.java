package ua.com.fielden.platform.security.tokens.functional;

import ua.com.fielden.platform.sample.domain.TgExpressionSupport;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.Template;

/// A security token for [TgExpressionSupport], which guards the assistance with expressions in DSL text editors.
///
public class TgExpressionSupport_CanExecute_Token implements ISecurityToken {
    private static final String ENTITY_TITLE = "Expression Support";
    public static final String TITLE = Template.EXECUTE.forTitle().formatted(ENTITY_TITLE);
    public static final String DESC = Template.EXECUTE.forDesc().formatted(ENTITY_TITLE);
}
