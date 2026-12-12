package ua.com.fielden.platform.security.tokens;

import org.junit.Test;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

public class TemplateTest {

    @Test
    public void class_name_of_a_token_identifies_its_template() {
        for (final var template : Template.values()) {
            final var className = template.forClassName().formatted("Entity", "property");
            assertThat(Stream.of(Template.values()).filter(it -> className.matches(it.forClassName().replace("%s", ".+"))))
                    .as("Templates that match [%s]", className)
                    .containsExactly(template);
        }
    }

}
