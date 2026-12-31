package ua.com.fielden.platform.entity;

import org.junit.Test;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.FirstLevelSecurityToken1;
import ua.com.fielden.platform.security.tokens.SecondLevelSecurityToken1;
import ua.com.fielden.platform.security.tokens.Template;
import ua.com.fielden.platform.security.tokens.open_simple_master.UserRoleMaster_CanOpen_Token;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanRead_Token;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanSave_Token;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.util.Collection;
import java.util.Map;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toMap;
import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.entity.SecurityMatrixInsertionPoint.TEMPLATE_DESC;
import static ua.com.fielden.platform.entity.SecurityMatrixInsertionPoint.TEMPLATE_LABEL;
import static ua.com.fielden.platform.security.tokens.Template.MASTER_OPEN;
import static ua.com.fielden.platform.security.tokens.Template.READ;
import static ua.com.fielden.platform.security.tokens.Template.SAVE;

public class SecurityMatrixInsertionPointTest extends AbstractDaoTestCase {

    @Test
    public void each_token_has_the_name_of_its_template() {
        final var tokens = tokensByName(securityMatrix());

        assertThat(templateOf(tokens, UserRole_CanSave_Token.class)).isEqualTo(SAVE.name());
        assertThat(templateOf(tokens, UserRole_CanRead_Token.class)).isEqualTo(READ.name());
        assertThat(templateOf(tokens, UserRoleMaster_CanOpen_Token.class)).isEqualTo(MASTER_OPEN.name());
    }

    @Test
    public void tokens_whose_class_names_match_no_template_have_none() {
        final var tokens = tokensByName(securityMatrix());

        assertThat(templateOf(tokens, FirstLevelSecurityToken1.class)).isNull();
        assertThat(templateOf(tokens, SecondLevelSecurityToken1.class)).isNull();
    }

    @Test
    public void templates_are_described_in_the_order_of_their_declaration() {
        final var templates = securityMatrix().getTokenTemplates();

        assertThat(templates.keySet()).containsExactly(Stream.of(Template.values()).map(Template::name).toArray(String[]::new));
        assertThat(templates.get(SAVE.name())).isEqualTo(Map.of(TEMPLATE_LABEL, SAVE.label(), TEMPLATE_DESC, SAVE.forDesc()));
    }

    private SecurityMatrixInsertionPoint securityMatrix() {
        return save(co(SecurityMatrixInsertionPoint.class).new_());
    }

    /// The template of a token that the matrix is known to have.
    ///
    private static String templateOf(final Map<String, SecurityTokenTreeNodeEntity> tokens, final Class<? extends ISecurityToken> tokenType) {
        assertThat(tokens).containsKey(tokenType.getName());
        return tokens.get(tokenType.getName()).getTemplate();
    }

    private static Map<String, SecurityTokenTreeNodeEntity> tokensByName(final SecurityMatrixInsertionPoint matrix) {
        return flatten(matrix.getTokens()).collect(toMap(SecurityTokenTreeNodeEntity::getKey, token -> token));
    }

    private static Stream<SecurityTokenTreeNodeEntity> flatten(final Collection<SecurityTokenTreeNodeEntity> tokens) {
        return tokens.stream().flatMap(token -> Stream.concat(Stream.of(token), flatten(token.getChildren())));
    }

}
