package ua.com.fielden.platform.dsl;

import static ua.com.fielden.platform.entity.exceptions.InvalidArgumentException.requireNonNull;

/// The kind of a completion, such as a parameter or a function.
/// Kinds are specific to a language, so its implementation declares them, usually as constants.
///
/// @param title        the name of the kind, which is displayed next to the completion.
/// @param colouredAs   the kind of tokens whose colour is used for `title`.
///
public record DslCompletionKind(String title, DslTokenKind colouredAs) {

    public DslCompletionKind {
        requireNonNull(title, "title");
        requireNonNull(colouredAs, "colouredAs");
    }

}
