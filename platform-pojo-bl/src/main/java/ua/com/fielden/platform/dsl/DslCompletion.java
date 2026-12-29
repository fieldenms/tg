package ua.com.fielden.platform.dsl;

import java.util.Optional;

import static java.util.Optional.of;
import static ua.com.fielden.platform.entity.exceptions.InvalidArgumentException.requireNonNull;

/// Something that can be inserted into a text.
///
/// Only [#range], [#text] and [#kind] are essential.
/// The rest can be added to a completion created with [#DslCompletion(DslRange, String, DslCompletionKind)]:
///
/// ```java
/// new DslCompletion(new DslRange(0, 7), "day.holiday", COMPONENT)
///         .withType("Hours")
///         .withDescription("Hours on a public holiday.")
///         .withExample("day.holiday * 2")
///         .withAlias("Public Holiday")
/// ```
///
/// @param range        the text to replace, e.g., the beginning of a name before the caret, or an empty range at the caret.
/// @param text         the text to insert.
/// @param label        what is displayed in the list, usually the same as `text`.
/// @param kind         the kind of the completion.
/// @param type         the type of the value, as it is called in the language.
/// @param description  a description, usually a few sentences.
///                     The list has a line of it for every completion, and all of it for the selected one, so the first sentence should suffice to choose a completion.
/// @param example      an example of use, which is displayed as code for the selected completion.
/// @param alias        another name that the completion is found by, such as the title of a property.
///                     It is not displayed, so users should be able to recognise the completion by the rest.
///
public record DslCompletion(
        DslRange range,
        String text,
        String label,
        DslCompletionKind kind,
        Optional<String> type,
        Optional<String> description,
        Optional<String> example,
        Optional<String> alias)
{

    public DslCompletion {
        requireNonNull(range, "range");
        requireNonNull(text, "text");
        requireNonNull(label, "label");
        requireNonNull(kind, "kind");
        requireNonNull(type, "type");
        requireNonNull(description, "description");
        requireNonNull(example, "example");
        requireNonNull(alias, "alias");
    }

    /// Creates a completion that is displayed as the text to insert.
    ///
    public DslCompletion(final DslRange range, final String text, final DslCompletionKind kind) {
        this(range, text, text, kind, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    }

    public DslCompletion withLabel(final String label) {
        return new DslCompletion(range, text, label, kind, type, description, example, alias);
    }

    public DslCompletion withType(final String type) {
        return new DslCompletion(range, text, label, kind, of(requireNonNull(type, "type")), description, example, alias);
    }

    public DslCompletion withDescription(final String description) {
        return new DslCompletion(range, text, label, kind, type, of(requireNonNull(description, "description")), example, alias);
    }

    public DslCompletion withExample(final String example) {
        return new DslCompletion(range, text, label, kind, type, description, of(requireNonNull(example, "example")), alias);
    }

    public DslCompletion withAlias(final String alias) {
        return new DslCompletion(range, text, label, kind, type, description, example, of(requireNonNull(alias, "alias")));
    }

}
