package ua.com.fielden.platform.sample.domain;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.expression.ast.AstNode;
import ua.com.fielden.platform.expression.dsl.AbstractExpressionSupport;

import java.util.Optional;

/// Support for the Expression Language in the properties of [TgEntityWithDslText].
/// Expressions refer to properties of a fuel usage or a vehicle, as chosen in the parent if there is one, or else in the entity itself.
///
public class TgExpressionSupport extends AbstractExpressionSupport<TgEntityWithDslText> {

    public static final String ERR_CONDITION_EXPECTED = "A condition is expected here, such as a comparison.";

    @Override
    protected Optional<Class<? extends AbstractEntity<?>>> contextType(final TgEntityWithDslText entity, final CharSequence property) {
        final var chosenIn = entity.getParent() != null ? entity.getParent() : entity;
        return Optional.of(chosenIn.isForFuelUsage() ? TgFuelUsage.class : TgVehicle.class);
    }

    @Override
    protected Optional<String> check(final AstNode expression, final TgEntityWithDslText entity, final CharSequence property) {
        return "condition".contentEquals(property) && expression.getConditionModel() == null
                ? Optional.of(ERR_CONDITION_EXPECTED)
                : Optional.empty();
    }

}
