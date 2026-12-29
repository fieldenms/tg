package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Injector;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.Test;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.MediaType;
import org.restlet.data.Method;
import org.restlet.data.Status;
import org.restlet.representation.StringRepresentation;
import org.restlet.routing.Router;
import ua.com.fielden.platform.dsl.DslSupportForTest_CanExecute_Token;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.open_simple_master.TgEntityWithDslTextMaster_CanOpen_Token;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.serialisation.api.ISerialiser;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.factories.webui.DslResourceFactory;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.resources.webui.test_entities.DslSupportForTest;
import ua.com.fielden.platform.web.resources.webui.test_entities.DslSupportWithoutToken;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.dsl.IDslSupport.DEFAULT_SUPPORTED_LENGTH;
import static ua.com.fielden.platform.sample.domain.TgEntityWithDslText.EXPRESSION_LENGTH;
import static ua.com.fielden.platform.serialisation.api.SerialiserEngines.JACKSON;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.CollectionUtil.linkedMapOf;
import static ua.com.fielden.platform.web.resources.RestServerUtil.ERR_INVALID_REQUEST_BODY;
import static ua.com.fielden.platform.web.resources.webui.DslResource.*;
import static ua.com.fielden.platform.web.resources.webui.test_entities.DslSupportForTest.*;

/// Tests for [DslResource], with requests as the editor sends them.
///
/// The language support is [DslSupportForTest], which reports the entity and the property that it was called with.
/// The data filter is covered by [DslResourceWithDataFilterTest].
///
public class DslResourceTest extends AbstractWebResourceWithDaoTestCase {

    private static final Class<TgEntityWithDslText> TYPE = TgEntityWithDslText.class;
    private static final String TYPE_NAME = TYPE.getName();

    /// Correct expressions, as validators of [TgEntityWithDslText] do not accept others.
    ///
    private static final String SAVED = "1 + 1", COMMITTED = "2 + 2";

    ////////////////////////////////////// Responses //////////////////////////////////////

    @Test
    public void analysis_consists_of_problems_and_tokens_and_has_the_opening_characters_of_the_language() {
        final var response = post(ANALYSIS, "expression", newEntityHolder(new_(TYPE, "E1"), Map.of()), "1 +\r\n x");

        assertEquals(Map.of(
                "problems", List.of(
                        Map.of("start", 0, "end", 7, "message", "property: expression, key: E1, expression: null, forFuelUsage: false, parent: null", "replacement", "replacement"),
                        Map.of("start", 7, "end", 7, "message", "1 +\r\n x")),
                "tokens", List.of(Map.of("start", 0, "end", 1, "kind", "KEYWORD")),
                "openingCharacters", "(\""), okJson(response));
    }

    @Test
    public void completions_have_only_those_details_that_are_specified() {
        final var response = postCompletion("condition", newEntityHolder(new_(TYPE, "E1"), Map.of()), "hol * 2", 3);

        assertEquals(Map.of("completions", List.of(
                Map.of("start", 0, "end", 3, "text", "hol * 2", "label", "hol * 2", "kind", "Parameter", "colouredAs", "NAME"),
                Map.of("start", 3, "end", 3, "text", "day.holiday", "label", "holiday", "kind", "Parameter", "colouredAs", "NAME",
                       "type", "Hours", "description", "property: condition, key: E1, expression: null, forFuelUsage: false, parent: null", "example", "day.holiday * 2", "alias", "Public Holiday"))), okJson(response));
    }

    @Test
    public void completions_can_be_requested_at_the_start_and_at_the_end_of_the_text() {
        final var holder = newEntityHolder(new_(TYPE, "E1"), Map.of());

        assertEquals(Status.SUCCESS_OK, postCompletion("expression", holder, "", 0).getStatus());
        assertEquals(Status.SUCCESS_OK, postCompletion("expression", holder, "hol", 0).getStatus());
        assertEquals(Status.SUCCESS_OK, postCompletion("expression", holder, "hol", 3).getStatus());
    }

    ////////////////////////////////////// Entity //////////////////////////////////////

    @Test
    public void new_entity_is_restored_with_its_unsaved_changes() {
        final var parent = save(new_(TYPE, "PARENT"));

        final var response = post(ANALYSIS, "expression", newEntityHolder(new_(TYPE, "E1"), linkedMapOf(
                t2("expression", modified(null, COMMITTED)),
                t2("forFuelUsage", modified(false, true)),
                t2("parent", linkedMapOf(t2("val", "PARENT"), t2("valId", parent.getId()), t2("origVal", null))))), "typed");

        assertEquals("property: expression, key: E1, expression: %s, forFuelUsage: true, parent: PARENT".formatted(COMMITTED), firstMessage(response));
    }

    @Test
    public void persisted_entity_is_restored_with_its_unsaved_changes() {
        final var entity = save(new_(TYPE, "E1").setExpression(SAVED).setForFuelUsage(true));

        assertEquals("property: condition, key: E1, expression: %s, forFuelUsage: true, parent: null".formatted(SAVED),
                     firstMessage(post(ANALYSIS, "condition", persistedEntityHolder(entity, Map.of()), "typed")));
        assertEquals("property: condition, key: E1, expression: %s, forFuelUsage: false, parent: null".formatted(COMMITTED),
                     firstMessage(post(ANALYSIS, "condition", persistedEntityHolder(entity, linkedMapOf(
                             t2("expression", modified(SAVED, COMMITTED)),
                             t2("forFuelUsage", modified(true, false)))), "typed")));
    }

    @Test
    public void nothing_is_saved() {
        final var entity = save(new_(TYPE, "E1").setExpression(SAVED));

        assertEquals(Status.SUCCESS_OK, post(ANALYSIS, "expression", persistedEntityHolder(entity, linkedMapOf(t2("expression", modified(SAVED, COMMITTED)))), "typed").getStatus());
        assertEquals(Status.SUCCESS_OK, post(ANALYSIS, "expression", newEntityHolder(new_(TYPE, "E2"), Map.of()), "typed").getStatus());

        final var saved = co(TYPE).findByKey("E1");
        assertEquals(SAVED, saved.getExpression());
        assertEquals(entity.getVersion(), saved.getVersion());
        assertNull(co(TYPE).findByKey("E2"));
    }

    @Test
    public void persisted_entity_that_does_not_exist_is_not_found() {
        final var entity = save(new_(TYPE, "E1"));
        final var holder = persistedEntityHolder(entity, Map.of());
        co$(TYPE).batchDelete(List.of(entity.getId()));

        assertRefused(Status.CLIENT_ERROR_NOT_FOUND, ERR_ENTITY_NOT_FOUND, () -> post(ANALYSIS, "expression", holder, "text"));
    }

    ////////////////////////////////////// Refusals //////////////////////////////////////

    @Test
    public void property_with_another_editor_is_not_found() {
        assertRefused(Status.CLIENT_ERROR_NOT_FOUND, ERR_NOT_FOUND, () -> post(ANALYSIS, "desc", validHolder(), "text"));
    }

    @Test
    public void property_without_an_editor_is_not_found() {
        assertRefused(Status.CLIENT_ERROR_NOT_FOUND, ERR_NOT_FOUND, () -> post(ANALYSIS, "parent", validHolder(), "text"));
        assertRefused(Status.CLIENT_ERROR_NOT_FOUND, ERR_NOT_FOUND, () -> post(ANALYSIS, "other", validHolder(), "text"));
    }

    @Test
    public void type_without_such_a_master_is_not_found() {
        for (final String typeName : List.of(TgVehicleModel.class.getName(), DslSupportForTest.class.getName(), "java.lang.String", "Other", TYPE.getSimpleName())) {
            assertRefused(Status.CLIENT_ERROR_NOT_FOUND, ERR_NOT_FOUND, () -> post("/dsl/%s/expression/analysis".formatted(typeName), body(validHolder(), "text")));
        }
    }

    @Test
    public void operation_other_than_analysis_and_completion_is_not_found() {
        assertRefused(Status.CLIENT_ERROR_NOT_FOUND, ERR_NOT_FOUND, () -> post("evaluation", "expression", validHolder(), "text"));
    }

    @Test
    public void user_without_the_token_for_the_language_support_is_refused_before_the_body_is_read() {
        removeAccessTo(DslSupportForTest_CanExecute_Token.class);

        assertRefused(Status.CLIENT_ERROR_FORBIDDEN, ERR_NOT_AUTHORISED, () -> post(ANALYSIS, "expression", validHolder(), "text"));
        assertRefused(Status.CLIENT_ERROR_FORBIDDEN, ERR_NOT_AUTHORISED, () -> postCompletion("expression", validHolder(), "text", 1));
        assertRefused(Status.CLIENT_ERROR_FORBIDDEN, ERR_NOT_AUTHORISED, () -> post(path(ANALYSIS, "expression"), "{"));
    }

    @Test
    public void token_for_opening_the_master_is_not_checked() {
        removeAccessTo(TgEntityWithDslTextMaster_CanOpen_Token.class);

        assertEquals(Status.SUCCESS_OK, post(ANALYSIS, "expression", validHolder(), "text").getStatus());
    }

    @Test
    public void language_support_without_a_token_is_refused_and_the_missing_token_is_logged() {
        final var events = new ArrayList<LogEvent>();
        logged(events, () -> assertRefused(Status.CLIENT_ERROR_FORBIDDEN, ERR_NOT_AUTHORISED, () -> post(ANALYSIS, "key", validHolder(), "text")));

        assertEquals(List.of("Language support [%s] is not available to users, as security token [DslSupportWithoutToken_CanExecute_Token] does not exist.".formatted(DslSupportWithoutToken.class.getName())),
                     events.stream().filter(event -> event.getLevel() == Level.ERROR).map(event -> event.getMessage().getFormattedMessage()).toList());
    }

    @Test
    public void text_longer_than_the_property_is_refused() {
        final var holder = validHolder();

        assertEquals(Status.SUCCESS_OK, post(ANALYSIS, "expression", holder, "x".repeat(EXPRESSION_LENGTH)).getStatus());
        assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_TEXT_IS_TOO_LONG.formatted(EXPRESSION_LENGTH),
                      () -> post(ANALYSIS, "expression", holder, "x".repeat(EXPRESSION_LENGTH + 1)));
    }

    @Test
    public void text_longer_than_the_default_limit_is_refused_if_the_property_has_no_limit() {
        final var holder = validHolder();

        assertEquals(Status.SUCCESS_OK, post(ANALYSIS, "condition", holder, "x".repeat(DEFAULT_SUPPORTED_LENGTH)).getStatus());
        assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_TEXT_IS_TOO_LONG.formatted(DEFAULT_SUPPORTED_LENGTH),
                      () -> postCompletion("condition", holder, "x".repeat(DEFAULT_SUPPORTED_LENGTH + 1), 0));
    }

    @Test
    public void body_that_is_not_a_context_is_refused() {
        for (final String body : List.of("", "{", "[]", "{\"text\": \"x\"}")) {
            assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_INVALID_REQUEST_BODY, () -> post(path(ANALYSIS, "expression"), body));
        }
    }

    @Test
    public void text_that_is_missing_or_is_not_a_string_is_refused() {
        for (final var customObject : List.<Map<String, Object>>of(Map.of(), Map.of(TEXT, 1))) {
            assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_INVALID_REQUEST_BODY,
                          () -> post(path(ANALYSIS, "expression"), serialise(validHolder().setCustomObject(customObject))));
        }
    }

    @Test
    public void caret_that_is_missing_or_outside_of_the_text_is_refused() {
        assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_INVALID_REQUEST_BODY, () -> post(COMPLETION, "expression", validHolder(), "text"));
        assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_INVALID_REQUEST_BODY, () -> postCompletion("expression", validHolder(), "text", -1));
        assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_INVALID_REQUEST_BODY, () -> postCompletion("expression", validHolder(), "text", 5));
    }

    @Test
    public void entity_should_be_either_persisted_or_new() {
        final var persisted = save(new_(TYPE, "E1"));
        final var neither = new CentreContextHolder().setModifHolder(modifHolder(null, 0L, Map.of()));
        final var both = newEntityHolder(new_(TYPE, "E2"), Map.of()).setModifHolder(modifHolder(persisted.getId(), 0L, Map.of()));
        final var invalidId = new CentreContextHolder().setModifHolder(new LinkedHashMap<>(Map.of("id", "other", "version", 0)));

        for (final var holder : List.of(neither, both, invalidId, new CentreContextHolder())) {
            assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_INVALID_REQUEST_BODY, () -> post(ANALYSIS, "expression", holder, "text"));
        }
    }

    @Test
    public void new_entity_of_another_type_is_refused() {
        assertRefused(Status.CLIENT_ERROR_BAD_REQUEST, ERR_INVALID_REQUEST_BODY,
                      () -> post(ANALYSIS, "expression", newEntityHolder(new_(TgVehicleModel.class, "M1"), Map.of()), "text"));
    }

    ////////////////////////////////////// Failures //////////////////////////////////////

    @Test
    public void failure_of_the_language_support_is_logged_with_its_cause_and_not_disclosed() {
        for (final var operation : List.of(ANALYSIS, COMPLETION)) {
            assertFailure(operation, TEXT_TO_THROW, IllegalStateException.class);
            assertFailure(operation, TEXT_TO_OVERFLOW_STACK, StackOverflowError.class);
        }
    }

    @Test
    public void range_that_exceeds_the_text_is_a_failure_of_the_language_support() {
        assertFailure(ANALYSIS, TEXT_TO_EXCEED, IndexOutOfBoundsException.class);
    }

    private void assertFailure(final String operation, final String text, final Class<? extends Throwable> causeType) {
        final var events = new ArrayList<LogEvent>();
        final var responses = new ArrayList<Response>();
        logged(events, () -> responses.add(postCompletion(operation, "expression", validHolder(), text, 0)));

        assertEquals(Status.SERVER_ERROR_INTERNAL, responses.getFirst().getStatus());
        final String content = content(responses.getFirst());
        assertTrue(content.contains(ERR_SUPPORT_FAILED));
        for (final String detail : List.of(FAILURE_MESSAGE, causeType.getSimpleName(), DslSupportForTest.class.getSimpleName())) {
            assertFalse("[%s] should not be disclosed.".formatted(detail), content.contains(detail));
        }

        final var errors = events.stream().filter(event -> event.getLevel() == Level.ERROR).toList();
        assertEquals(1, errors.size());
        assertEquals("Language support [%s] has failed for [TgEntityWithDslText.expression].".formatted(DslSupportForTest.class.getName()), errors.getFirst().getMessage().getFormattedMessage());
        assertEquals(causeType, errors.getFirst().getThrown().getClass());
    }

    /// Adds the events that [DslResource] logs during `action` to `events`.
    ///
    private static void logged(final List<LogEvent> events, final Runnable action) {
        final String loggerName = DslResource.class.getName();
        final var appender = new AbstractAppender(DslResourceTest.class.getSimpleName(), null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(final LogEvent event) {
                if (loggerName.equals(event.getLoggerName())) {
                    events.add(event.toImmutable());
                }
            }
        };
        appender.start();
        final var loggerConfig = ((LoggerContext) LogManager.getContext(false)).getConfiguration().getLoggerConfig(loggerName);
        loggerConfig.addAppender(appender, null, null);
        try {
            action.run();
        } finally {
            loggerConfig.removeAppender(appender.getName());
            appender.stop();
        }
    }

    ////////////////////////////////////// Requests //////////////////////////////////////

    /// Asserts that `request` is refused, and does not reach the language support.
    ///
    private void assertRefused(final Status status, final String message, final Supplier<Response> request) {
        final int calls = CALLS.get();
        final var response = request.get();
        assertEquals(status, response.getStatus());
        final String content = content(response);
        assertTrue(content, content.contains(message));
        assertEquals("The language support should not be called.", calls, CALLS.get());
    }

    private CentreContextHolder validHolder() {
        return newEntityHolder(new_(TYPE, "E1"), Map.of());
    }

    private static CentreContextHolder newEntityHolder(final AbstractEntity<?> entity, final Map<String, Object> modifiedProperties) {
        return new CentreContextHolder().setOriginallyProducedEntity(entity).setModifHolder(modifHolder(null, 0L, modifiedProperties));
    }

    private static CentreContextHolder persistedEntityHolder(final AbstractEntity<?> entity, final Map<String, Object> modifiedProperties) {
        return new CentreContextHolder().setModifHolder(modifHolder(entity.getId(), entity.getVersion(), modifiedProperties));
    }

    private static Map<String, Object> modifHolder(final Long id, final Long version, final Map<String, Object> modifiedProperties) {
        final Map<String, Object> map = linkedMapOf(t2("id", id), t2("version", version), t2("@@touchedProps", List.copyOf(modifiedProperties.keySet())));
        map.putAll(modifiedProperties);
        return map;
    }

    private static Map<String, Object> modified(final Object originalValue, final Object value) {
        return linkedMapOf(t2("val", value), t2("origVal", originalValue));
    }

    private static String path(final String operation, final String property) {
        return "/dsl/%s/%s/%s".formatted(TYPE_NAME, property, operation);
    }

    private Response post(final String operation, final String property, final CentreContextHolder holder, final String text) {
        return post(path(operation, property), body(holder, text));
    }

    private Response postCompletion(final String property, final CentreContextHolder holder, final String text, final int caret) {
        return postCompletion(COMPLETION, property, holder, text, caret);
    }

    private Response postCompletion(final String operation, final String property, final CentreContextHolder holder, final String text, final int caret) {
        return post(path(operation, property), serialise(holder.setCustomObject(new LinkedHashMap<>(Map.of(TEXT, text, CARET, caret)))));
    }

    private Response post(final String path, final String body) {
        final var router = new Router(new Context());
        router.attach(DslResourceFactory.BINDING_PATH, new DslResourceFactory(getInstance(IWebUiConfig.class), getInstance(Injector.class)));
        final var request = new Request(Method.POST, "https://tgdev.com" + path, new StringRepresentation(body, MediaType.APPLICATION_JSON));
        request.getResourceRef().setBaseRef("https://tgdev.com"); // routes are matched relative to it
        final var response = new Response(request);
        router.handle(request, response);
        return response;
    }

    private String body(final CentreContextHolder holder, final String text) {
        return serialise(holder.setCustomObject(new LinkedHashMap<>(Map.of(TEXT, text))));
    }

    private String serialise(final CentreContextHolder holder) {
        return new String(getInstance(ISerialiser.class).serialise(holder, JACKSON), UTF_8);
    }

    private static String content(final Response response) {
        try {
            return new String(new GZIPInputStream(response.getEntity().getStream()).readAllBytes(), UTF_8);
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private Map<?, ?> okJson(final Response response) {
        assertEquals(Status.SUCCESS_OK, response.getStatus());
        return getInstance(RestServerUtil.class).restoreJsonMap(new StringRepresentation(content(response), MediaType.APPLICATION_JSON));
    }

    @SuppressWarnings("unchecked")
    private String firstMessage(final Response response) {
        return (String) ((List<Map<String, Object>>) okJson(response).get("problems")).getFirst().get("message");
    }

    /// Removes `token` from the role of the current user.
    ///
    private void removeAccessTo(final Class<? extends ISecurityToken> token) {
        final SecurityRoleAssociationCo co$ = co$(SecurityRoleAssociation.class);
        co$.removeAssociations(Set.of(co$.new_().setRole(co(UserRole.class).findByKey(UNIT_TEST_ROLE)).setSecurityToken(token)));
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
