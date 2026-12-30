package ua.com.fielden.platform.expression.exception.semantic;

import ua.com.fielden.platform.expression.Token;

/// An error indicating that an expression always divides by zero.
///
public class DivisionByZeroException extends SemanticException {

    public static final String ERR_DIVISION_BY_ZERO = "Division by zero.";

    /// @param token  the division operator.
    ///
    public DivisionByZeroException(final Token token) {
        super(ERR_DIVISION_BY_ZERO, token.beginIndex, token);
    }

}
