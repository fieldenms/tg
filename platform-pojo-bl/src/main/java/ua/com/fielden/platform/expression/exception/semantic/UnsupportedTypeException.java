package ua.com.fielden.platform.expression.exception.semantic;

import ua.com.fielden.platform.expression.Token;

import java.util.Optional;

/**
 * An error indicating semantic type exception.
 * 
 * @author TG Team
 * 
 */
public class UnsupportedTypeException extends SemanticException {

    private static final String ERR_UNSUPPORTED_TYPE = "Type %s is not supported here.";

    private final Class<?> offendingType;
    private final Class<?> expectedType;

    /**
     * This constructor should be used when a custom error message is preferable to the default one.
     * 
     * @param msg
     *            -- custom error message
     * @param offendingType
     *            -- type of the operand or property that cases problem
     * @param token
     *            -- token, which is offended by specified type
     */
    public UnsupportedTypeException(final String msg, final Class<?> offendingType, final Token token) {
        this(msg, offendingType, null, token);
    }

    /**
     * A shorter version of the exception constructor, which provides a default error message.
     * 
     * @param offendingType
     * @param token
     */
    public UnsupportedTypeException(final Class<?> offendingType, final Token token) {
        this(offendingType, null, token);
    }

    /// Creates an exception with the default error message for an operand that should be of a certain type.
    ///
    /// @param offendingType  the type of the operand.
    /// @param expectedType   the type that the operand should be of.
    /// @param token          the token of the operand.
    ///
    public UnsupportedTypeException(final Class<?> offendingType, final Class<?> expectedType, final Token token) {
        this(ERR_UNSUPPORTED_TYPE.formatted(offendingType.getName()), offendingType, expectedType, token);
    }

    private UnsupportedTypeException(final String msg, final Class<?> offendingType, final Class<?> expectedType, final Token token) {
        super(msg, token.beginIndex, token);
        this.offendingType = offendingType;
        this.expectedType = expectedType;
    }

    /// Returns the type that the operand should be of, if there is only one such type.
    ///
    public Optional<Class<?>> getExpectedType() {
        return Optional.ofNullable(expectedType);
    }

    public Class<?> getOffendingType() {
        return offendingType;
    }

}
