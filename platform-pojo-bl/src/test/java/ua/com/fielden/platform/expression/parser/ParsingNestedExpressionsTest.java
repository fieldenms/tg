package ua.com.fielden.platform.expression.parser;

import org.junit.Test;
import ua.com.fielden.platform.expression.ExpressionLexer;
import ua.com.fielden.platform.expression.ExpressionParser;
import ua.com.fielden.platform.expression.exception.RecognitionException;

import static org.junit.Assert.*;

public class ParsingNestedExpressionsTest {

    @Test(timeout = 10_000)
    public void time_to_parse_conditions_in_nested_parentheses_does_not_double_with_every_level() throws Exception {
        assertNotNull(parser("(".repeat(50) + "a > 1" + ")".repeat(50)).parse());
        assertNotNull(parser("(".repeat(50) + "a > 1" + " && b > 2)".repeat(50)).parse());
    }

    @Test
    public void furthest_position_is_the_first_token_that_does_not_fit_any_rule() throws Exception {
        assertFurthestPositionOfInvalid(3, "a > 1 b");
        assertFurthestPositionOfInvalid(4, "(a > 1 b)");
        assertFurthestPositionOfInvalid(3, "1 + 2)");
        assertFurthestPositionOfInvalid(3, "CASE WHEN 1 THEN 2 END");
    }

    @Test
    public void furthest_position_is_the_number_of_tokens_if_the_input_is_incomplete() throws Exception {
        assertFurthestPositionOfInvalid(2, "1 +");
        assertFurthestPositionOfInvalid(5, "MAX(a) >");
        assertFurthestPositionOfInvalid(5, "(a > 1 &&");
    }

    @Test
    public void furthest_position_is_the_number_of_tokens_for_valid_input() throws Exception {
        final var parser = parser("a + 1");
        parser.parse();
        assertEquals(3, parser.getFurthestPosition());
    }

    private static void assertFurthestPositionOfInvalid(final int expected, final String text) throws Exception {
        final var parser = parser(text);
        assertThrows(RecognitionException.class, parser::parse);
        assertEquals(text, expected, parser.getFurthestPosition());
    }

    private static ExpressionParser parser(final String text) throws Exception {
        return new ExpressionParser(new ExpressionLexer(text).tokenize());
    }

}
