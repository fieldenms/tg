package ua.com.fielden.platform.dsl;

import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;

/// A range of characters in a text, such as that of a token.
///
/// The positions are those of `char` values, as in [String#substring(int, int)].
/// They refer to exactly the text that was analysed, incl. its line breaks.
/// An empty range designates a place in the text, e.g., where something is missing.
///
/// @param start  the position of the first character, starting from 0.
/// @param end    the position after the last character.
///
public record DslRange(int start, int end) {

    public static final String ERR_INVALID_RANGE = "Range [%s, %s) is invalid: its start should not be negative, nor exceed its end.";

    public DslRange {
        if (start < 0 || end < start) {
            throw new InvalidArgumentException(ERR_INVALID_RANGE.formatted(start, end));
        }
    }

    /// Returns an empty range, which designates the place at `position`.
    ///
    public static DslRange at(final int position) {
        return new DslRange(position, position);
    }

}
