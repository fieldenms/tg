package ua.com.fielden.platform.security.tokens;

import net.bytebuddy.ByteBuddy;
import org.junit.Test;
import ua.com.fielden.platform.security.AuditModuleToken;
import ua.com.fielden.platform.security.ISecurityToken;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;
import static ua.com.fielden.platform.security.tokens.Template.READ;

public class TemplateTest {

    @Test
    public void class_name_of_a_token_identifies_its_template() {
        for (final var template : Template.values()) {
            final var className = template.forClassName().formatted("Entity", "property");
            assertThat(Stream.of(Template.values()).filter(it -> it.matches(className)))
                    .as("Templates that match [%s]", className)
                    .containsExactly(template);
        }
    }

    @Test
    public void template_of_a_token_is_identified_by_the_class_of_the_token() {
        for (final var template : Template.values()) {
            assertThat(Template.of(tokenType("tokens." + template.forClassName().formatted("Entity", "property")))).contains(template);
        }
    }

    @Test
    public void template_of_a_token_is_identified_by_the_simple_name_of_its_class() {
        // The fully qualified name would match the format of READ_PROP.
        assertThat(Template.of(tokenType("of.Entity_CanRead_Token.tokens.Entity_CanApprove_Token"))).isEmpty();
    }

    @Test
    public void default_token_which_applies_to_any_entity_has_a_template() {
        assertThat(Template.of(tokenType("tokens." + READ.forClassName().formatted("")))).contains(READ);
    }

    @Test
    public void token_with_a_class_name_that_matches_no_template_has_no_template() {
        assertThat(Template.of(AuditModuleToken.class)).isEmpty();
        assertThat(Template.of(tokenType("tokens.Entity_CanApproveOwn_Token"))).isEmpty();
        assertThat(Template.of(tokenType("tokens.Entity_CanRead_TokenForReports"))).isEmpty();
    }

    @Test
    public void labels_of_templates_are_unique_and_have_no_placeholders() {
        assertThat(Template.values()).extracting(Template::label).doesNotHaveDuplicates().noneMatch(label -> label.contains("%s"));
        assertThat(MAIN_MENU_ITEM_ACCESS.label()).isEqualTo("Can Access · main menu");
    }

    private static Class<? extends ISecurityToken> tokenType(final String name) {
        return new ByteBuddy().subclass(ISecurityToken.class).name(name).make().load(TemplateTest.class.getClassLoader()).getLoaded();
    }

}
