package ua.com.fielden.platform.security.user;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.junit.Test;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.attachment.Attachment_CanRead_Token;
import ua.com.fielden.platform.security.tokens.user.User_CanRead_Token;
import ua.com.fielden.platform.security.tokens.user.User_CanSave_Token;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.util.ArrayList;
import java.util.List;

import static org.apache.logging.log4j.LogManager.getContext;
import static org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY;
import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.*;
import static ua.com.fielden.platform.security.user.SecurityRoleAssociation.ROLE;
import static ua.com.fielden.platform.security.user.SecurityRoleAssociation.SECURITY_TOKEN;
import static ua.com.fielden.platform.security.user.SecurityRoleAssociationDao.MSG_DELETED_SECURITY_ROLE_ASSOCIATIONS_WITH_NON_EXISTING_TOKENS;
import static ua.com.fielden.platform.utils.CollectionUtil.concatList;

public class SecurityRoleAssociationTest extends AbstractDaoTestCase {

    @Test
    public void addAssociations_creates_records_for_all_specified_associations() {
        final var userRole = save(new_(UserRole.class, "TEST_ROLE_01", "Test role 01").setActive(true));
        final SecurityRoleAssociationCo coSecurityRoleAssociation = co(SecurityRoleAssociation.class);

        final var tokens1 = List.of(User_CanSave_Token.class, User_CanRead_Token.class);
        coSecurityRoleAssociation.addAssociations(tokens1.stream().map(tok -> new_(SecurityRoleAssociation.class).setRole(userRole).setSecurityToken(tok)).toList());
        assertThat(tokensForRole(userRole)).containsExactlyInAnyOrderElementsOf(tokens1);

        final var tokens2 = List.of(Attachment_CanRead_Token.class);
        coSecurityRoleAssociation.addAssociations(tokens2.stream().map(tok -> new_(SecurityRoleAssociation.class).setRole(userRole).setSecurityToken(tok)).toList());
        assertThat(tokensForRole(userRole)).containsExactlyInAnyOrderElementsOf(concatList(tokens1, tokens2));

        coSecurityRoleAssociation.addAssociations(List.of());

        assertThat(tokensForRole(userRole)).containsExactlyInAnyOrderElementsOf(concatList(tokens1, tokens2));
    }

    @Test
    public void associations_with_tokens_that_do_not_exist_are_deleted_and_logged_with_the_names_of_the_tokens_and_the_keys_of_the_roles() {
        final var roleA = save(new_(UserRole.class, "TEST_ROLE_A", "Test role A").setActive(true));
        final var roleB = save(new_(UserRole.class, "TEST_ROLE_B", "Test role B").setActive(true));
        final SecurityRoleAssociationCo coSecurityRoleAssociation = co(SecurityRoleAssociation.class);
        coSecurityRoleAssociation.addAssociations(List.of(
                new_(SecurityRoleAssociation.class).setRole(roleB).setSecurityToken(RemovedSecond_MainMenuCanAccess_Token.class),
                new_(SecurityRoleAssociation.class).setRole(roleA).setSecurityToken(RemovedSecond_MainMenuCanAccess_Token.class),
                new_(SecurityRoleAssociation.class).setRole(roleA).setSecurityToken(RemovedFirst_CanRead_Token.class),
                new_(SecurityRoleAssociation.class).setRole(roleA).setSecurityToken(User_CanRead_Token.class)));

        final var messages = messagesLoggedBySecurityRoleAssociationDao(coSecurityRoleAssociation::findAllAssociations);

        assertThat(messages).containsExactly(MSG_DELETED_SECURITY_ROLE_ASSOCIATIONS_WITH_NON_EXISTING_TOKENS.formatted(
                3, "%s [TEST_ROLE_A], %s [TEST_ROLE_A, TEST_ROLE_B]".formatted(RemovedFirst_CanRead_Token.class.getName(), RemovedSecond_MainMenuCanAccess_Token.class.getName())));
        assertThat(tokensForRole(roleA)).containsExactly(User_CanRead_Token.class);
        assertThat(tokensForRole(roleB)).isEmpty();
    }

    /// Tokens that the security token provider does not have, as their package is not that of the tokens, like those of removed menu items.
    public static class RemovedFirst_CanRead_Token implements ISecurityToken {}
    public static class RemovedSecond_MainMenuCanAccess_Token implements ISecurityToken {}

    /// Returns the messages that [SecurityRoleAssociationDao] logs at level `INFO` and above while `action` runs.
    /// Tests log the platform at level `ERROR` only, so the DAO has a logger configuration of its own meanwhile.
    ///
    private static List<String> messagesLoggedBySecurityRoleAssociationDao(final Runnable action) {
        final var loggerName = SecurityRoleAssociationDao.class.getName();
        final var messages = new ArrayList<String>();
        final var appender = new AbstractAppender(SecurityRoleAssociationTest.class.getSimpleName(), null, null, true, EMPTY_ARRAY) {
            @Override
            public void append(final LogEvent event) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        final var context = (LoggerContext) getContext(false);
        final var configuration = context.getConfiguration();
        final var loggerConfig = new LoggerConfig(loggerName, Level.INFO, false);
        loggerConfig.addAppender(appender, null, null);
        configuration.addLogger(loggerName, loggerConfig);
        context.updateLoggers();
        try {
            action.run();
        } finally {
            configuration.removeLogger(loggerName);
            context.updateLoggers();
            appender.stop();
        }
        return messages;
    }

    private List<Class<? extends ISecurityToken>> tokensForRole(final UserRole role) {
        return co(SecurityRoleAssociation.class).getAllEntities(
                from(select(SecurityRoleAssociation.class).where()
                             .prop(ROLE).eq().val(role)
                             .model())
                .with(fetchIdOnly(SecurityRoleAssociation.class).with(SECURITY_TOKEN))
                .model())
                .stream()
                .<Class<? extends ISecurityToken>>map(SecurityRoleAssociation::getSecurityToken)
                .toList();
    }

}
