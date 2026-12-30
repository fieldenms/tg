package ua.com.fielden.platform.dsl;

import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.Template;

/// A security token for `DslSupportForTest`, the language support of DSL text editors in tests for web resources.
///
public class DslSupportForTest_CanExecute_Token implements ISecurityToken {
    private static final String ENTITY_TITLE = "DSL Support For Test";
    public static final String TITLE = Template.EXECUTE.forTitle().formatted(ENTITY_TITLE);
    public static final String DESC = Template.EXECUTE.forDesc().formatted(ENTITY_TITLE);
}
