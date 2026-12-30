package ua.com.fielden.platform.expression.ast.visitor;

import org.junit.Test;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.annotation.KeyType;
import ua.com.fielden.platform.entity.annotation.Observable;
import ua.com.fielden.platform.expression.ExpressionLexer;
import ua.com.fielden.platform.expression.ExpressionParser;
import ua.com.fielden.platform.expression.ast.AstNode;
import ua.com.fielden.platform.expression.ast.AstWalker;
import ua.com.fielden.platform.expression.exception.semantic.UnsupportedTypeException;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static ua.com.fielden.platform.expression.EgTokenCategory.*;
import static ua.com.fielden.platform.expression.ast.visitor.TypeEnforcementVisitor.ERR_INAPPLICABLE_LEFT_OPERAND;
import static ua.com.fielden.platform.expression.ast.visitor.TypeEnforcementVisitor.ERR_INAPPLICABLE_RIGHT_OPERAND;

/// A test case for operands of type boolean and `NULL`, to which arithmetic operations do not apply.
///
public class TypeEnforcementForInapplicableOperandsTest {

    private static final List<String>
            OPERATORS = List.of("+", "-", "*", "/"),
            INAPPLICABLE = List.of("TRUE", "FALSE", "NULL", "flag", "maybeFlag");

    @Test
    public void arithmetic_operations_do_not_apply_to_two_boolean_or_NULL_operands() {
        for (final var operator : OPERATORS) {
            for (final var left : INAPPLICABLE) {
                for (final var right : INAPPLICABLE) {
                    assertRefused("%s %s %s".formatted(left, operator, right), operator);
                }
            }
        }
    }

    @Test
    public void arithmetic_operations_do_not_apply_to_a_number_and_a_boolean_or_NULL_operand() {
        for (final var operator : OPERATORS) {
            for (final var operand : INAPPLICABLE) {
                for (final var number : List.of("1", "2.5", "number")) {
                    assertRefused("%s %s %s".formatted(number, operator, operand), operator);
                    assertRefused("%s %s %s".formatted(operand, operator, number), operator);
                }
            }
        }
    }

    @Test
    public void the_message_names_the_first_operand_that_does_not_apply() {
        assertEquals(ERR_INAPPLICABLE_LEFT_OPERAND.formatted("boolean", PLUS), assertRefused("flag + NULL", "+").getMessage());
        assertEquals(ERR_INAPPLICABLE_RIGHT_OPERAND.formatted("Null", DIV), assertRefused("1 / NULL", "/").getMessage());
    }

    @Test
    public void boolean_and_NULL_operands_can_still_be_compared_and_used_in_conditions() throws Exception {
        for (final var text : List.of("flag = TRUE", "flag <> maybeFlag", "number <> NULL", "flag = TRUE && number = NULL")) {
            assertEquals(text, boolean.class, typed(text).getType());
        }
        assertEquals(Integer.class, typed("CASE WHEN flag = TRUE THEN 1 ELSE 2 END * 2").getType());
    }

    private static UnsupportedTypeException assertRefused(final String text, final String operator) {
        final var ex = assertThrows(text, UnsupportedTypeException.class, () -> typed(text));
        assertEquals(text, operator, ex.token().text.trim());
        return ex;
    }

    private static AstNode typed(final String text) throws Exception {
        final var ast = new ExpressionParser(new ExpressionLexer(text).tokenize()).parse();
        new AstWalker(ast, new TypeEnforcementVisitor(EntityWithFlags.class)).walk();
        return ast;
    }

    @KeyType(String.class)
    public static class EntityWithFlags extends AbstractEntity<String> {

        @IsProperty
        private boolean flag;

        @IsProperty
        private Boolean maybeFlag;

        @IsProperty
        private Integer number;

        public boolean isFlag() {
            return flag;
        }

        @Observable
        public EntityWithFlags setFlag(final boolean flag) {
            this.flag = flag;
            return this;
        }

        public Boolean getMaybeFlag() {
            return maybeFlag;
        }

        @Observable
        public EntityWithFlags setMaybeFlag(final Boolean maybeFlag) {
            this.maybeFlag = maybeFlag;
            return this;
        }

        public Integer getNumber() {
            return number;
        }

        @Observable
        public EntityWithFlags setNumber(final Integer number) {
            this.number = number;
            return this;
        }

    }

}
