package ua.com.fielden.platform.web.resources.webui.test_entities;

import ua.com.fielden.platform.dsl.*;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static ua.com.fielden.platform.dsl.DslTokenKind.*;

/// Language support that reports what it was called with, for tests of requests from DSL text editors.
///
/// Some texts make it fail, see the constants.
///
public class DslSupportForTest implements IDslSupport<TgEntityWithDslText> {

    public static final String
            TEXT_TO_THROW = "throw",
            TEXT_TO_OVERFLOW_STACK = "overflow",
            TEXT_TO_EXCEED = "exceed",
            FAILURE_MESSAGE = "A detail for the log.";

    public static final DslCompletionKind PARAMETER = new DslCompletionKind("Parameter", NAME);

    /// The number of calls, for tests of requests that should not reach the language support.
    ///
    public static final AtomicInteger CALLS = new AtomicInteger();

    /// Describes the entity and the property that the language support is called with.
    ///
    public static String describe(final TgEntityWithDslText entity, final CharSequence property) {
        return "property: %s, key: %s, expression: %s, forFuelUsage: %s, parent: %s".formatted(
                property, entity.getKey(), entity.getExpression(), entity.isForFuelUsage(), entity.getParent());
    }

    @Override
    public DslAnalysis analyse(final TgEntityWithDslText entity, final CharSequence property, final String text) {
        CALLS.incrementAndGet();
        failIfNecessary(text);
        final int end = text.equals(TEXT_TO_EXCEED) ? text.length() + 1 : text.length();
        return new DslAnalysis(
                List.of(new DslProblem(new DslRange(0, end), describe(entity, property), "replacement"),
                        new DslProblem(DslRange.at(text.length()), text)),
                List.of(new DslToken(new DslRange(0, 1), KEYWORD)));
    }

    @Override
    public List<DslCompletion> complete(final TgEntityWithDslText entity, final CharSequence property, final String text, final int caret) {
        CALLS.incrementAndGet();
        failIfNecessary(text);
        return List.of(
                new DslCompletion(new DslRange(0, caret), text, PARAMETER),
                new DslCompletion(DslRange.at(caret), "day.holiday", PARAMETER)
                        .withLabel("holiday").withType("Hours").withDescription(describe(entity, property)).withExample("day.holiday * 2").withAlias("Public Holiday"));
    }

    @Override
    public String openingCharacters() {
        return "(\"";
    }

    private static void failIfNecessary(final String text) {
        if (text.equals(TEXT_TO_THROW)) {
            throw new IllegalStateException(FAILURE_MESSAGE);
        }
        if (text.equals(TEXT_TO_OVERFLOW_STACK)) {
            failIfNecessary(text);
        }
    }

}
