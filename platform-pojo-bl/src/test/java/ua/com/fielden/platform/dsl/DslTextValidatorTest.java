package ua.com.fielden.platform.dsl;

import com.google.inject.Injector;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.Test;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.exceptions.EntityDefinitionException;
import ua.com.fielden.platform.entity.exceptions.EntityException;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.entity.validation.test_entities.EntityWithDslTextValidation;
import ua.com.fielden.platform.entity.validation.test_entities.EntityWithDslTextValidation.WordSupport;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.test.CommonEntityTestIocModuleWithPropertyFactory;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.dsl.DslTextValidator.*;
import static ua.com.fielden.platform.dsl.IDslSupport.DEFAULT_SUPPORTED_LENGTH;
import static ua.com.fielden.platform.entity.validation.test_entities.EntityWithDslTextValidation.WordSupport.*;
import static ua.com.fielden.platform.sample.domain.TgExpressionSupport.ERR_CONDITION_EXPECTED;

public class DslTextValidatorTest {

    private final Injector injector = new ApplicationInjectorFactory().add(new CommonEntityTestIocModuleWithPropertyFactory()).getInjector();
    private final EntityFactory factory = injector.getInstance(EntityFactory.class);

    @Test
    public void text_without_problems_is_accepted() {
        final var entity = newEntity("price").setText("price price");

        assertAccepted("price price", entity, "text");
    }

    @Test
    public void text_with_problems_is_refused_with_all_of_them() {
        final var entity = newEntity("price").setText("price").setText("prise price x prise");

        assertRefused("3 problems in Text.<extended/>“prise” is not known.<br>“x” is not known.<br>“prise” is not known.", entity, "text");
        assertEquals("The previous value should be kept.", "price", entity.getText());
    }

    @Test
    public void text_quoted_in_messages_is_not_html() {
        final var entity = newEntity("price").setText("<b>&</b>");

        assertRefused("1 problem in Text.<extended/>“&lt;b&gt;&amp;&lt;/b&gt;” is not known.", entity, "text");
    }

    @Test
    public void text_is_validated_again_when_a_property_that_it_depends_on_changes() {
        final var entity = newEntity("price").setText("price");

        entity.setWord("cost");
        assertRefused("1 problem in Text.<extended/>“price” is not known.", entity, "text");

        entity.setWord("price");
        assertAccepted("price", entity, "text");
    }

    @Test
    public void missing_value_is_accepted_without_analysis() {
        final var entity = newEntity("price").setText("price");
        CALLS.clear();

        entity.setText(null);

        assertAccepted(null, entity, "text");
        assertEquals(List.of(), CALLS);
    }

    @Test
    public void language_support_is_called_with_the_name_of_the_property_and_the_exact_text() {
        CALLS.clear();

        newEntity("price").setText(" price\r\n").setUnlimitedText("cost ");

        assertEquals(List.of("text:  price\r\n", "unlimitedText: cost "), CALLS);
    }

    @Test
    public void text_that_is_too_long_to_be_analysed_is_refused_even_if_the_property_has_no_limit() {
        final var entity = newEntity("x".repeat(DEFAULT_SUPPORTED_LENGTH));

        entity.setUnlimitedText("x".repeat(DEFAULT_SUPPORTED_LENGTH));
        assertAccepted("x".repeat(DEFAULT_SUPPORTED_LENGTH), entity, "unlimitedText");

        CALLS.clear();
        entity.setUnlimitedText("x".repeat(DEFAULT_SUPPORTED_LENGTH + 1));
        assertRefused("Unlimited Text cannot be checked, as it is longer than 20000 characters.", entity, "unlimitedText");
        assertEquals(List.of(), CALLS);
    }

    @Test
    public void supported_length_is_that_of_the_property_or_the_default_if_there_is_no_limit() {
        assertEquals(20, IDslSupport.maxSupportedLength(EntityWithDslTextValidation.class, "text"));
        assertEquals("The length is unlimited.", DEFAULT_SUPPORTED_LENGTH, IDslSupport.maxSupportedLength(EntityWithDslTextValidation.class, "unlimitedText"));
        assertEquals("The length is not declared.", DEFAULT_SUPPORTED_LENGTH, IDslSupport.maxSupportedLength(EntityWithDslTextValidation.class, "word"));
    }

    @Test
    public void text_is_refused_if_the_language_support_throws_an_exception_which_is_logged() {
        assertRefusedAfterFailure(TEXT_TO_THROW, IllegalStateException.class);
    }

    @Test
    public void text_is_refused_if_it_is_nested_too_deeply_for_the_language_support() {
        assertRefusedAfterFailure(TEXT_TO_OVERFLOW_STACK, StackOverflowError.class);
    }

    @Test
    public void declaration_without_a_language_support_is_an_error_even_for_a_missing_value() {
        final MetaProperty<String> property = newEntity("price").getProperty("textWithoutSupport");

        for (final String text : new String[] { "price", null }) {
            final var exception = assertThrows(EntityException.class, () -> property.setValue(text, true));
            assertEquals(EntityDefinitionException.class, exception.getCause().getClass());
            assertEquals(ERR_NO_SUPPORT.formatted("EntityWithDslTextValidation", "textWithoutSupport"), exception.getCause().getMessage());
        }
    }

    @Test
    public void expressions_of_the_example_are_validated_as_its_editors_mark_them() {
        final var entity = factory.newEntity(TgEntityWithDslText.class);

        entity.setExpression("prise + 1").setCondition("price + 1");
        assertRefused("1 problem in Expression.<extended/>Property “prise” does not exist in " + TgVehicle.ENTITY_TITLE + ".", entity, "expression");
        assertRefused("1 problem in Condition.<extended/>" + ERR_CONDITION_EXPECTED, entity, "condition");

        entity.setExpression("purchasePrice + 1").setCondition("purchasePrice > 1");
        assertAccepted("purchasePrice + 1", entity, "expression");
        assertAccepted("purchasePrice > 1", entity, "condition");

        entity.setForFuelUsage(true);
        assertRefused("1 problem in Expression.<extended/>Property “purchasePrice” does not exist in Tg Fuel Usage.", entity, "expression");
        assertRefused("1 problem in Condition.<extended/>Property “purchasePrice” does not exist in Tg Fuel Usage.", entity, "condition");
    }

    private void assertRefusedAfterFailure(final String text, final Class<? extends Throwable> causeType) {
        final var entity = newEntity("price");
        final var events = new ArrayList<LogEvent>();

        logged(events, () -> entity.setText(text));

        assertRefused("Text cannot be checked due to an error.", entity, "text");
        assertEquals(1, events.size());
        assertEquals(Level.ERROR, events.getFirst().getLevel());
        assertEquals(ERR_SUPPORT_FAILED_FOR_PROPERTY.formatted(WordSupport.class.getName(), "EntityWithDslTextValidation", "text"), events.getFirst().getMessage().getFormattedMessage());
        assertEquals(causeType, events.getFirst().getThrown().getClass());
    }

    private EntityWithDslTextValidation newEntity(final String word) {
        return factory.newEntity(EntityWithDslTextValidation.class).setWord(word);
    }

    private static void assertAccepted(final String expected, final AbstractEntity<?> entity, final String property) {
        final MetaProperty<String> metaProperty = entity.getProperty(property);
        assertNull(metaProperty.getFirstFailure());
        assertEquals(expected, entity.get(property));
    }

    private static void assertRefused(final String message, final AbstractEntity<?> entity, final String property) {
        final MetaProperty<String> metaProperty = entity.getProperty(property);
        assertNotNull("[%s] should be refused.".formatted(property), metaProperty.getFirstFailure());
        assertEquals(message, metaProperty.getFirstFailure().getMessage());
    }

    /// Adds the events that [DslTextValidator] logs during `action` to `events`.
    ///
    private static void logged(final List<LogEvent> events, final Runnable action) {
        final String loggerName = DslTextValidator.class.getName();
        final var appender = new AbstractAppender(DslTextValidatorTest.class.getSimpleName(), null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(final LogEvent event) {
                if (loggerName.equals(event.getLoggerName())) {
                    events.add(event.toImmutable());
                }
            }
        };
        appender.start();
        final var loggerConfig = ((LoggerContext) LogManager.getContext(false)).getConfiguration().getLoggerConfig(loggerName);
        loggerConfig.addAppender(appender, null, null);
        try {
            action.run();
        } finally {
            loggerConfig.removeAppender(appender.getName());
            appender.stop();
        }
    }

}
