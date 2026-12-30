package ua.com.fielden.platform.sample.domain;

import org.junit.Test;
import ua.com.fielden.platform.dsl.DslProblem;
import ua.com.fielden.platform.dsl.DslRange;
import ua.com.fielden.platform.security.tokens.Template;
import ua.com.fielden.platform.security.tokens.functional.TgExpressionSupport_CanExecute_Token;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static ua.com.fielden.platform.sample.domain.TgExpressionSupport.ERR_CONDITION_EXPECTED;

public class TgExpressionSupportTest {

    private final TgExpressionSupport support = new TgExpressionSupport();

    @Test
    public void names_depend_on_the_choice_in_the_entity() {
        final var entity = new TgEntityWithDslText();
        assertEquals(List.of("purchasePrice"), complete(entity, "purchaseP"));
        assertEquals(List.of(), complete(entity, "pricePer"));

        entity.setForFuelUsage(true);
        assertEquals(List.of(), complete(entity, "purchaseP"));
        assertEquals(List.of("pricePerLitre"), complete(entity, "pricePer"));
    }

    @Test
    public void choice_in_the_parent_takes_precedence() {
        final var entity = new TgEntityWithDslText().setForFuelUsage(true).setParent(new TgEntityWithDslText());
        assertEquals(List.of("purchasePrice"), complete(entity, "purchaseP"));
        assertEquals(List.of(), complete(entity, "pricePer"));
    }

    @Test
    public void only_a_condition_is_suitable_for_property_condition() {
        final var entity = new TgEntityWithDslText();
        assertEquals(List.of(new DslProblem(new DslRange(0, 9), ERR_CONDITION_EXPECTED)), support.analyse(entity, "condition", "price + 1").problems());
        assertEquals(List.of(), support.analyse(entity, "condition", "price > 1").problems());
        assertEquals(List.of(), support.analyse(entity, "expression", "price + 1").problems());
    }

    @Test
    public void name_of_the_token_corresponds_to_the_name_of_the_support() {
        assertEquals(Template.EXECUTE.forClassName().formatted(TgExpressionSupport.class.getSimpleName()), TgExpressionSupport_CanExecute_Token.class.getSimpleName());
    }

    private List<String> complete(final TgEntityWithDslText entity, final String text) {
        return support.complete(entity, "expression", text, text.length()).stream().map(completion -> completion.text()).toList();
    }

}
