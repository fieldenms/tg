package ua.com.fielden.platform.web.view.master.api.impl;

import org.junit.Test;
import ua.com.fielden.platform.dsl.DslAnalysis;
import ua.com.fielden.platform.dsl.DslCompletion;
import ua.com.fielden.platform.dsl.IDslSupport;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.web.centre.api.impl.helpers.FunctionalEntity;
import ua.com.fielden.platform.web.view.master.api.IMaster;
import ua.com.fielden.platform.web.view.master.api.actions.MasterActions;
import ua.com.fielden.platform.web.view.master.api.helpers.IPropertySelector;
import ua.com.fielden.platform.web.view.master.api.widgets.dsltext.impl.DslTextWidget;
import ua.com.fielden.platform.web.view.master.exceptions.EntityMasterConfigurationException;

import java.util.List;
import java.util.Optional;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.sample.domain.TgEntityWithDslText.EXPRESSION_LENGTH;
import static ua.com.fielden.platform.web.centre.api.actions.impl.EntityActionBuilder.action;
import static ua.com.fielden.platform.web.centre.api.context.impl.EntityCentreContextSelector.context;
import static ua.com.fielden.platform.web.interfaces.ILayout.Device.DESKTOP;
import static ua.com.fielden.platform.web.view.master.api.helpers.impl.WidgetSelector.ERR_INVALID_PROPERTY_FOR_DSL_TEXT;
import static ua.com.fielden.platform.web.view.master.api.helpers.impl.WidgetSelector.ERR_MISSING_DSL_SUPPORT;
import static ua.com.fielden.platform.web.view.master.api.widgets.dsltext.impl.DslTextWidget.DEFAULT_SUPPORTED_LENGTH;

/// Tests for the configuration of DSL text editors in entity masters, which are declared with `asDslText`.
///
public class SimpleMasterBuilderDslTextTest {

    /// Language support for entities of one type.
    ///
    public static class ExpressionSupport implements IDslSupport<TgEntityWithDslText> {
        @Override public DslAnalysis analyse(final TgEntityWithDslText entity, final CharSequence property, final String text) { return new DslAnalysis(List.of(), List.of()); }
        @Override public List<DslCompletion> complete(final TgEntityWithDslText entity, final CharSequence property, final String text, final int caret) { return List.of(); }
    }

    /// Language support for entities of any type.
    ///
    public static class GeneralSupport implements IDslSupport<AbstractEntity<?>> {
        @Override public DslAnalysis analyse(final AbstractEntity<?> entity, final CharSequence property, final String text) { return new DslAnalysis(List.of(), List.of()); }
        @Override public List<DslCompletion> complete(final AbstractEntity<?> entity, final CharSequence property, final String text, final int caret) { return List.of(); }
    }

    @Test
    public void editor_is_imported_and_receives_what_its_requests_need() {
        final String out = render(master().addProp("expression").asDslText(ExpressionSupport.class).also());

        assertTrue(out.contains("import '/resources/editors/tg-dsl-text-editor.js';"));
        final String editor = editorOf("expression", out);
        assertTrue(editor.contains("property-name='expression'"));
        assertTrue(editor.contains("entity-type='%s'".formatted(TgEntityWithDslText.class.getName())));
        assertTrue(editor.contains("create-modified-properties-holder='[[_createModifiedPropertiesHolder]]'"));
        assertTrue(editor.contains("originally-produced-entity='[[_originallyProducedEntity]]'"));
        assertTrue(editor.contains("validation-callback='[[validate]]'"));
    }

    @Test
    public void type_of_language_support_is_not_disclosed_to_the_client() {
        final String out = render(master().addProp("expression").asDslText(ExpressionSupport.class).also());

        assertFalse(out.contains(ExpressionSupport.class.getSimpleName()));
    }

    @Test
    public void supported_length_is_that_of_the_property_or_the_default_if_the_property_has_no_limit() {
        final String out = render(master()
                .addProp("expression").asDslText(ExpressionSupport.class).also()
                .addProp("condition").asDslText(ExpressionSupport.class).also());

        assertTrue(editorOf("expression", out).contains("max-supported-length='%s'".formatted(EXPRESSION_LENGTH)));
        assertTrue(editorOf("condition", out).contains("max-supported-length='%s'".formatted(DEFAULT_SUPPORTED_LENGTH)));
        assertEquals("Property [desc] does not declare its length.", DEFAULT_SUPPORTED_LENGTH, DslTextWidget.maxSupportedLength(FunctionalEntity.class, "desc"));
    }

    @Test
    public void height_follows_the_text_unless_it_is_specified() {
        final String editor = editorOf("expression", render(master().addProp("expression").asDslText(ExpressionSupport.class).also()));

        assertFalse(editor.contains(" height="));
        assertTrue(editor.contains(" min-height='25px'"));
    }

    @Test
    public void specified_heights_are_passed_to_the_editor() {
        final String editor = editorOf("expression", render(master().addProp("expression").asDslText(ExpressionSupport.class).withHeight(120).withMinHeight(60).also()));

        assertTrue(editor.contains(" height='120px'"));
        assertTrue(editor.contains(" min-height='60px'"));
    }

    @Test
    public void validation_can_be_skipped() {
        final String editor = editorOf("expression", render(master().addProp("expression").asDslText(ExpressionSupport.class).skipValidation().also()));

        assertTrue(editor.contains("validation-callback='[[doNotValidate]]'"));
    }

    @Test
    public void editor_can_have_an_action() {
        final var action = action(FunctionalEntity.class).withContext(context().withMasterEntity().build()).icon("editor:functions").shortDesc("Test").build();
        final var master = done(master().addProp("expression").asDslText(ExpressionSupport.class).withHeight(120).withMinHeight(60).withAction(action).also());

        assertEquals(List.of(action), master.streamActionConfigs().toList());
        assertTrue(render(master).contains("slot='property-action'"));
    }

    @Test
    public void language_support_is_found_only_for_properties_with_a_DSL_text_editor() {
        final var master = done(master()
                .addProp("desc").asMultilineText().also()
                .addProp("expression").asDslText(ExpressionSupport.class).also()
                .addProp("condition").asDslText(GeneralSupport.class).also());

        assertEquals(Optional.of(ExpressionSupport.class), master.dslSupportTypeFor("expression"));
        assertEquals(Optional.of(GeneralSupport.class), master.dslSupportTypeFor("condition"));
        assertEquals("An editor of another kind.", Optional.empty(), master.dslSupportTypeFor("desc"));
        assertEquals("A property without an editor.", Optional.empty(), master.dslSupportTypeFor("key"));
        assertEquals("There is no such property.", Optional.empty(), master.dslSupportTypeFor("other"));
    }

    @Test
    public void property_that_is_not_a_String_is_refused_and_named() {
        final var ex = assertThrows(EntityMasterConfigurationException.class, () -> master().addProp("parent").asDslText(ExpressionSupport.class));

        assertEquals(ERR_INVALID_PROPERTY_FOR_DSL_TEXT.formatted("TgEntityWithDslText", "parent", TgEntityWithDslText.class.getName()), ex.getMessage());
    }

    @Test
    public void missing_language_support_is_refused_and_the_property_is_named() {
        final var ex = assertThrows(EntityMasterConfigurationException.class, () -> master().addProp("expression").asDslText(null));

        assertEquals(ERR_MISSING_DSL_SUPPORT.formatted("TgEntityWithDslText", "expression"), ex.getMessage());
    }

    private static IPropertySelector<TgEntityWithDslText> master() {
        return new SimpleMasterBuilder<TgEntityWithDslText>().forEntity(TgEntityWithDslText.class);
    }

    private static IMaster<TgEntityWithDslText> done(final IPropertySelector<TgEntityWithDslText> selector) {
        return selector
                .addAction(MasterActions.REFRESH)
                .addAction(MasterActions.SAVE)
                .setActionBarLayoutFor(DESKTOP, Optional.empty(), "[]")
                .setLayoutFor(DESKTOP, Optional.empty(), "[]")
                .done();
    }

    private static String render(final IPropertySelector<TgEntityWithDslText> selector) {
        return render(done(selector));
    }

    private static String render(final IMaster<TgEntityWithDslText> master) {
        return master.render().render().toString();
    }

    /// Returns the opening tag of the editor for `property`.
    ///
    private static String editorOf(final String property, final String master) {
        final int start = master.indexOf("<tg-dsl-text-editor id='editor_4_%s'".formatted(property));
        assertTrue("There is no editor for [%s].".formatted(property), start >= 0);
        return master.substring(start, master.indexOf(">", start));
    }

}
