package ua.com.fielden.platform.web.resources.webui;

import org.junit.Test;
import ua.com.fielden.platform.dsl.DslTextValidator;
import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslTextCo;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.dsl.DslTextValidator.ERR_PROBLEM;

/// Tests that [DslTextValidator] prevents saving a text with problems, for persisted entities.
///
public class DslTextValidatorWithDaoTest extends AbstractWebResourceWithDaoTestCase {

    @Test
    public void text_with_problems_cannot_be_saved() {
        final var entity = save(newEntity("E1").setExpression("price + 1"));

        final var failure = assertThrows(Result.class, () -> save(entity.setExpression("prise + 1")));

        assertTrue(failure.getMessage(), failure.getMessage().startsWith(ERR_PROBLEM.formatted("Expression")));
        assertEquals("price + 1", find("E1").getExpression());
    }

    @Test
    public void text_is_validated_again_when_the_parent_that_it_depends_on_changes() {
        final var forFuelUsages = save(newEntity("PARENT").setForFuelUsage(true));
        final var entity = save(newEntity("E1").setExpression("price + 1").setCondition("price > 1"));

        entity.setParent(forFuelUsages);
        assertFalse(isValid(entity, "expression"));
        assertFalse(isValid(entity, "condition"));

        entity.setParent(null);
        assertTrue(isValid(entity, "expression"));
        assertTrue(isValid(entity, "condition"));
    }

    @Test
    public void saved_text_that_has_become_incorrect_does_not_prevent_saving_other_changes() {
        final var parent = save(newEntity("PARENT"));
        save(newEntity("E1").setParent(parent).setExpression("price + 1"));
        save(parent.setForFuelUsage(true));

        final var entity = find("E1");
        assertTrue(isValid(entity, "expression"));
        save(entity.setLocked(true));

        assertTrue(find("E1").isLocked());
        assertEquals("price + 1", find("E1").getExpression());
    }

    private TgEntityWithDslText newEntity(final String key) {
        return new_(TgEntityWithDslText.class, key);
    }

    private TgEntityWithDslText find(final String key) {
        return co$(TgEntityWithDslText.class).findByKeyAndFetch(TgEntityWithDslTextCo.FETCH_PROVIDER.fetchModel(), key);
    }

    private static boolean isValid(final TgEntityWithDslText entity, final String property) {
        final MetaProperty<String> metaProperty = entity.getProperty(property);
        return metaProperty.isValid();
    }

    @Override
    public boolean saveDataPopulationScriptToFile() {
        return false;
    }

    @Override
    public boolean useSavedDataPopulationScript() {
        return false;
    }

}
