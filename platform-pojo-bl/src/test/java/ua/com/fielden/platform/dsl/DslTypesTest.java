package ua.com.fielden.platform.dsl;

import org.junit.Test;
import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;
import ua.com.fielden.platform.entity.validation.test_entities.EntityWithDslTextValidation.WordSupport;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.dsl.DslRange.ERR_INVALID_RANGE;
import static ua.com.fielden.platform.dsl.DslTokenKind.NAME;
import static ua.com.fielden.platform.entity.exceptions.InvalidArgumentException.ERR_NULL_ARGUMENT;

/// Tests for the types that an implementation of [IDslSupport] returns.
///
public class DslTypesTest {

    private static final DslRange RANGE = new DslRange(1, 3);
    private static final DslCompletionKind PARAMETER = new DslCompletionKind("Parameter", NAME);

    @Test
    public void range_can_be_empty() {
        assertEquals(new DslRange(5, 5), DslRange.at(5));
        assertEquals(new DslRange(0, 0), DslRange.at(0));
    }

    @Test
    public void range_cannot_start_before_the_text_nor_end_before_its_start() {
        assertEquals(ERR_INVALID_RANGE.formatted(-1, 3), assertThrows(InvalidArgumentException.class, () -> new DslRange(-1, 3)).getMessage());
        assertEquals(ERR_INVALID_RANGE.formatted(4, 3), assertThrows(InvalidArgumentException.class, () -> new DslRange(4, 3)).getMessage());
    }

    @Test
    public void analysis_does_not_change_with_the_lists_it_was_created_from() {
        final var problems = new ArrayList<>(List.of(new DslProblem(RANGE, "Wrong.")));
        final var tokens = new ArrayList<>(List.of(new DslToken(RANGE, NAME)));
        final var analysis = new DslAnalysis(problems, tokens);

        problems.clear();
        tokens.clear();

        assertEquals(1, analysis.problems().size());
        assertEquals(1, analysis.tokens().size());
    }

    @Test
    public void problem_has_a_replacement_only_if_it_is_specified() {
        assertEquals(Optional.empty(), new DslProblem(RANGE, "Wrong.").replacement());
        assertEquals(Optional.of("right"), new DslProblem(RANGE, "Wrong.", "right").replacement());
        assertEquals("Offending text can be removed.", Optional.of(""), new DslProblem(RANGE, "Wrong.", "").replacement());
    }

    @Test
    public void completion_is_displayed_as_the_text_to_insert_unless_a_label_is_specified() {
        final var completion = new DslCompletion(RANGE, "hours", PARAMETER);

        assertEquals("hours", completion.label());
        assertEquals("Hours", completion.withLabel("Hours").label());
        assertEquals("hours", completion.withLabel("Hours").text());
    }

    @Test
    public void completion_details_are_added_independently_and_leave_the_original_as_is() {
        final var completion = new DslCompletion(RANGE, "hours", PARAMETER);
        final var detailed = completion.withAlias("Time").withExample("hours * 2").withDescription("Worked hours.").withType("Number").withLabel("Hours");

        assertEquals(new DslCompletion(RANGE, "hours", "Hours", PARAMETER, Optional.of("Number"), Optional.of("Worked hours."), Optional.of("hours * 2"), Optional.of("Time")), detailed);
        assertEquals(detailed, completion.withLabel("Hours").withType("Number").withDescription("Worked hours.").withExample("hours * 2").withAlias("Time"));
        assertEquals(new DslCompletion(RANGE, "hours", "hours", PARAMETER, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()), completion);
    }

    @Test
    public void trigger_characters_are_a_comma_and_all_common_brackets_and_quotes_by_default() {
        assertEquals("([{,\"'`", new WordSupport().triggerCharacters());
    }

    @Test
    public void missing_values_are_reported_by_name() {
        assertMissing("range", () -> new DslProblem(null, "Wrong."));
        assertMissing("message", () -> new DslProblem(RANGE, null));
        assertMissing("replacement", () -> new DslProblem(RANGE, "Wrong.", (String) null));
        assertMissing("replacement", () -> new DslProblem(RANGE, "Wrong.", (Optional<String>) null));
        assertMissing("range", () -> new DslToken(null, NAME));
        assertMissing("kind", () -> new DslToken(RANGE, null));
        assertMissing("title", () -> new DslCompletionKind(null, NAME));
        assertMissing("colouredAs", () -> new DslCompletionKind("Parameter", null));
        assertMissing("range", () -> new DslCompletion(null, "hours", PARAMETER));
        assertMissing("text", () -> new DslCompletion(RANGE, null, PARAMETER));
        assertMissing("kind", () -> new DslCompletion(RANGE, "hours", null));
        final var completion = new DslCompletion(RANGE, "hours", PARAMETER);
        assertMissing("label", () -> completion.withLabel(null));
        assertMissing("type", () -> completion.withType(null));
        assertMissing("description", () -> completion.withDescription(null));
        assertMissing("example", () -> completion.withExample(null));
        assertMissing("alias", () -> completion.withAlias(null));
    }

    private static void assertMissing(final String name, final Runnable action) {
        assertEquals(ERR_NULL_ARGUMENT.formatted(name), assertThrows(InvalidArgumentException.class, action::run).getMessage());
    }

}
