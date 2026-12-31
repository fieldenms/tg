package ua.com.fielden.platform.dsl;

import java.util.Optional;

import static ua.com.fielden.platform.entity.exceptions.InvalidArgumentException.requireNonNull;

/// A problem in a text.
///
/// @param range        the offending text, or an empty range for the place where something is missing.
/// @param message      a message for the user, usually a sentence or two.
/// @param replacement  the text to replace `range` with to correct the problem, if known.
///                     An empty string removes the offending text.
///
public record DslProblem(DslRange range, String message, Optional<String> replacement) {

    public DslProblem {
        requireNonNull(range, "range");
        requireNonNull(message, "message");
        requireNonNull(replacement, "replacement");
    }

    /// Creates a problem without a replacement.
    ///
    public DslProblem(final DslRange range, final String message) {
        this(range, message, Optional.empty());
    }

    /// Creates a problem that is corrected by replacing `range` with `replacement`.
    ///
    public DslProblem(final DslRange range, final String message, final String replacement) {
        this(range, message, Optional.of(requireNonNull(replacement, "replacement")));
    }

}
