package ua.com.fielden.platform.dsl;

import static ua.com.fielden.platform.entity.exceptions.InvalidArgumentException.requireNonNull;

/// A token of a text, which is displayed in the colour of its kind.
///
public record DslToken(DslRange range, DslTokenKind kind) {

    public DslToken {
        requireNonNull(range, "range");
        requireNonNull(kind, "kind");
    }

}
