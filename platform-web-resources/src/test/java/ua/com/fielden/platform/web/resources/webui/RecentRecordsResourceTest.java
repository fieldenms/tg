package ua.com.fielden.platform.web.resources.webui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import com.google.inject.Injector;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.junit.Before;
import org.junit.Test;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.MediaType;
import org.restlet.data.Method;
import org.restlet.data.Status;
import org.restlet.representation.StringRepresentation;
import ua.com.fielden.platform.basic.config.IApplicationSettings;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.PersistentEntityInfo;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.sample.domain.TgVehicleMake;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.open_simple_master.UserRoleMaster_CanOpen_Token;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanDelete_Token;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanRead_Token;
import ua.com.fielden.platform.security.user.*;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.app.config.IWebUiBuilder;
import ua.com.fielden.platform.web.app.exceptions.WebUiBuilderException;
import ua.com.fielden.platform.web.factories.webui.RecentRecordsResourceFactory;
import ua.com.fielden.platform.web.interfaces.impl.NoOpUserPreferencesProvider;
import ua.com.fielden.platform.web.resources.webui.test_entities.OpenTgVehicleMakeMasterAction;
import ua.com.fielden.platform.web.resources.webui.test_entities.OpenTgVehicleMakeMasterActionProducer;
import ua.com.fielden.security.tokens.compound_master_menu.UserMaster_OpenMain_MenuItem_CanAccess_Token;
import ua.com.fielden.security.tokens.open_compound_master.OpenUserMasterAction_CanOpen_Token;
import ua.com.fielden.security.tokens.open_simple_master.UserAndRoleAssociationMaster_CanOpen_Token;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import java.util.zip.GZIPInputStream;

import static java.util.stream.Collectors.joining;
import static org.apache.logging.log4j.LogManager.getContext;
import static org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY;
import static org.apache.commons.lang3.StringUtils.substringAfterLast;
import static org.apache.commons.lang3.StringUtils.substringBefore;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static ua.com.fielden.platform.entity.AbstractEntity.DESC;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.web.action.StandardMastersWebUiConfig.createEntityEditMaster;
import static ua.com.fielden.platform.web.app.config.WebUiBuilder.ERR_RECENT_RECORDS_NOT_PERSISTENT;
import static ua.com.fielden.platform.web.resources.RestServerUtil.ERR_INVALID_REQUEST_BODY;
import static ua.com.fielden.platform.web.resources.test.TestDataFilter.HIDDEN_ROLE;
import static ua.com.fielden.platform.web.resources.webui.ApplicationConfigurationResource.buildConfiguration;
import static ua.com.fielden.platform.web.resources.webui.RecentRecordsResource.*;
import static ua.com.fielden.platform.web.view.master.EntityMaster.noUiFunctionalMaster;
import static ua.com.fielden.platform.web.view.master.api.compound.Compound.openEdit;

/// A test case for recent records: [RecentRecordsResource], and the types that are included into them.
///
/// The records are user roles (a simple master), users (a compound master that is guarded by a token), and makes of vehicles (a compound master that is not).
///
public class RecentRecordsResourceTest extends AbstractEntityCentreConfigTestCase {

    private static final String
            USER_WHO_CAN_OPEN = "USER_WHO_CAN_OPEN",
            USER_WHO_CANNOT_OPEN = "USER_WHO_CANNOT_OPEN",
            BASE_USER = "BASE_USER";

    @Inject private Injector injector;

    @Before
    public void signInAsUserWhoCanOpen() {
        signIn(USER_WHO_CAN_OPEN);
    }

    ////////////////////////////////// Records that are available //////////////////////////////////

    @Test
    public void records_are_returned_with_keys_and_descriptions_in_the_order_of_the_request() {
        final var records = List.of(role("ROLE_B"), make("MERC"), findUser(BASE_USER), role("ROLE_A"));

        final var instance = find(records);

        assertThat(describe(instance)).containsExactly("UserRole ROLE_B: Role B", "TgVehicleMake MERC: Mercedes", "User BASE_USER: ", "UserRole ROLE_A: Role A");
        assertThat(ids(instance)).containsExactlyElementsOf(records.stream().map(AbstractEntity::getId).toList());
    }

    @Test
    public void composite_keys_are_returned_with_their_members() {
        final var association = co(UserAndRoleAssociation.class).findByKey(findUser(USER_WHO_CAN_OPEN), role("ROLE_A"));

        final var record = find(List.of(association)).path(0);

        assertThat(record.path("user").path("key").asText()).isEqualTo(USER_WHO_CAN_OPEN);
        assertThat(record.path("userRole").path("key").asText()).isEqualTo("ROLE_A");
    }

    @Test
    public void keys_and_descriptions_are_the_current_ones() {
        final var make = make("MERC");
        final var changedMake = co$(TgVehicleMake.class).findByKey("MERC");
        changedMake.set(KEY, "MB");
        changedMake.set(DESC, "Mercedes-Benz");
        save(changedMake);

        assertThat(describe(find(List.of(make)))).containsExactly("TgVehicleMake MB: Mercedes-Benz");
    }

    @Test
    public void record_that_is_requested_twice_is_returned_once() {
        assertThat(describe(find(List.of(role("ROLE_A"), role("ROLE_A"))))).containsExactly("UserRole ROLE_A: Role A");
    }

    @Test
    public void no_records_are_returned_if_none_are_requested() {
        assertThat(describe(find(List.of()))).isEmpty();
    }

    ////////////////////////////////// Records that are left out //////////////////////////////////

    @Test
    public void deleted_records_are_left_out() {
        final var records = List.of(role("ROLE_B"), role("ROLE_A"));
        assertThat(describe(find(records))).containsExactly("UserRole ROLE_B: Role B", "UserRole ROLE_A: Role A");

        co$(UserRole.class).batchDelete(Set.of(role("ROLE_B").getId()));

        assertThat(describe(find(records))).containsExactly("UserRole ROLE_A: Role A");
    }

    @Test
    public void records_of_types_whose_masters_the_user_cannot_open_are_left_out() {
        final var records = List.of(role("ROLE_A"), findUser(BASE_USER), make("MERC"));
        assertThat(describe(find(records))).hasSize(3);

        signIn(USER_WHO_CANNOT_OPEN);

        // Opening of the master for makes is not guarded.
        assertThat(describe(find(records))).containsExactly("TgVehicleMake MERC: Mercedes");
    }

    @Test
    public void records_that_are_hidden_by_the_data_filter_are_left_out() {
        assertThat(describe(find(List.of(role(HIDDEN_ROLE), role("ROLE_A"))))).containsExactly("UserRole ROLE_A: Role A");
    }

    @Test
    public void records_of_unknown_types_and_of_types_without_masters_or_tokens_are_left_out() {
        final var model = save(new_(TgVehicleModel.class, "316", "316").setMake(make("MERC")));
        final var vehicle = save(new_(TgVehicle.class, "CAR1", "CAR1").setModel(model));
        final var request = body(json("fielden.Unknown", 1L), json("java.lang.String", 1L), json(vehicle), json(model), json(role("ROLE_A")));

        assertThat(describe(send(request, webUiConfig).instance())).containsExactly("UserRole ROLE_A: Role A");
    }

    @Test
    public void records_of_compound_masters_that_have_no_links_are_left_out() {
        final var config = new EmptyWebUiConfig(injector);
        config.configApp().includeIntoRecentRecords(Set.of(TgVehicleMake.class));
        config.configApp().register(noUiFunctionalMaster(OpenTgVehicleMakeMasterAction.class, OpenTgVehicleMakeMasterActionProducer.class, injector));
        final var request = body(json(make("MERC")));
        assertThat(describe(send(request, config).instance())).isEmpty();

        config.configApp().registerOpenMasterAction(TgVehicleMake.class, openEdit(OpenTgVehicleMakeMasterAction.class, "Make", null));

        assertThat(describe(send(request, config).instance())).containsExactly("TgVehicleMake MERC: Mercedes");
    }

    @Test
    public void records_of_types_that_are_not_included_are_left_out() {
        final var config = new EmptyWebUiConfig(injector);
        config.configApp().register(createEntityEditMaster(injector));
        config.configApp().register(UserRoleWebUiConfig.register(injector, config.configApp()).master);
        final var request = body(json(role("ROLE_A")));
        assertThat(describe(send(request, config).instance())).isEmpty();

        config.configApp().includeIntoRecentRecords(Set.of(UserRole.class));

        assertThat(describe(send(request, config).instance())).containsExactly("UserRole ROLE_A: Role A");
    }

    ////////////////////////////////// Failures //////////////////////////////////

    @Test
    public void request_that_exceeds_the_query_time_budget_fails_rather_than_leaves_records_out() {
        final var reply = send(body(json(role("ROLE_A"))), new RecentRecordsResourceFactory(webUiConfig, injector, Duration.ZERO));

        assertThat(reply.status()).isEqualTo(Status.SERVER_ERROR_INTERNAL);
        assertThat(reply.result().path("instance").isArray()).isFalse();
        assertThat(reply.result().path("ex").isObject()).isTrue();
    }

    @Test
    public void malformed_request_fails_rather_than_leaves_records_out() {
        Stream.of("{}", "{\"records\": 1}", "{\"records\": [1]}", body("{\"id\": 1}"), body("{\"type\": \"fielden.Unknown\"}"), body("{\"type\": \"fielden.Unknown\", \"id\": \"1\"}"), "[")
                .forEach(request -> {
                    final var reply = send(request, webUiConfig);
                    assertThat(reply.status()).as(request).isEqualTo(Status.CLIENT_ERROR_BAD_REQUEST);
                    assertThat(reply.result().path("message").asText()).as(request).isEqualTo(ERR_INVALID_REQUEST_BODY);
                });
    }

    @Test
    public void what_is_wrong_with_a_malformed_request_is_logged_without_its_content() {
        final var logged = messagesLoggedByRecentRecordsResource(() -> Stream.of(
                "{}",
                "{\"records\": \"fielden.Secret\"}",
                body("{\"type\": \"fielden.Secret\", \"id\": \"1\"}"),
                body(json("fielden.Unknown", 1L), "{\"type\": \"fielden.Secret\"}")
        ).forEach(request -> assertThat(send(request, webUiConfig).status()).as(request).isEqualTo(Status.CLIENT_ERROR_BAD_REQUEST)));

        assertThat(logged).containsExactly(
                WARN_NO_LIST_OF_RECORDS.formatted(KEY_RECORDS),
                WARN_NO_LIST_OF_RECORDS.formatted(KEY_RECORDS),
                WARN_INVALID_RECORD.formatted(0, KEY_TYPE, KEY_ID),
                WARN_INVALID_RECORD.formatted(1, KEY_TYPE, KEY_ID));
    }

    @Test
    public void request_with_more_records_than_allowed_fails_rather_than_leaves_records_out() {
        final var role = role("ROLE_A");
        final var allowed = send(body(records(role, MAX_RECORDS)), webUiConfig);
        assertThat(describe(allowed.instance())).containsExactly("UserRole ROLE_A: Role A");

        final var reply = send(body(records(role, MAX_RECORDS + 1)), webUiConfig);

        assertThat(reply.status()).isEqualTo(Status.CLIENT_ERROR_BAD_REQUEST);
        assertThat(reply.result().path("message").asText()).isEqualTo(ERR_TOO_MANY_RECORDS.formatted(MAX_RECORDS));
        assertThat(reply.result().path("instance").isArray()).isFalse();
    }

    ////////////////////////////////// Included types //////////////////////////////////

    /// A test for [IWebUiBuilder#includeIntoRecentRecords(Set)].
    ///
    @Test
    public void types_included_by_the_application_accumulate_and_are_provided_to_a_client() {
        final var config = new EmptyWebUiConfig(injector);
        assertIncluded(config);

        config.configApp().includeIntoRecentRecords(Set.of(UserRole.class)).includeIntoRecentRecords(Set.of(TgVehicleMake.class, TgVehicleModel.class));

        assertIncluded(config, TgVehicleMake.class, TgVehicleModel.class, UserRole.class);
    }

    @Test
    public void types_that_are_not_persistent_cannot_be_included() {
        final var config = new EmptyWebUiConfig(injector);

        assertThatThrownBy(() -> config.configApp().includeIntoRecentRecords(Set.of(UserRole.class, PersistentEntityInfo.class)))
                .isInstanceOf(WebUiBuilderException.class)
                .hasMessage(ERR_RECENT_RECORDS_NOT_PERSISTENT.formatted(PersistentEntityInfo.class.getName()));

        assertIncluded(config);
    }

    @SafeVarargs
    private void assertIncluded(final IWebUiConfig config, final Class<? extends AbstractEntity<?>>... types) {
        assertThat(config.typesIncludedIntoRecentRecords()).containsExactlyInAnyOrder(types);
        assertThat(buildConfiguration(config, getInstance(IApplicationSettings.class), getInstance(IDates.class), new NoOpUserPreferencesProvider(), null))
                .extractingByKey("typesIncludedIntoRecentRecords", list(String.class))
                .containsExactly(Stream.of(types).map(Class::getName).sorted().toArray(String[]::new));
    }

    ////////////////////////////////// Population //////////////////////////////////

    @Override
    protected void populateDomain() {
        super.populateDomain();

        save(new_(TgVehicleMake.class, "MERC", "Mercedes"));
        save(new_(UserRole.class, "ROLE_B", "Role B"));
        save(new_(UserRole.class, HIDDEN_ROLE, "Hidden Role"));

        final var baseUser = save(newUser(BASE_USER, null));
        createUserWithRole(USER_WHO_CAN_OPEN, baseUser, save(new_(UserRole.class, "ROLE_A", "Role A").setActive(true)),
                           List.of(UserRoleMaster_CanOpen_Token.class, OpenUserMasterAction_CanOpen_Token.class, UserAndRoleAssociationMaster_CanOpen_Token.class, UserRole_CanDelete_Token.class));
        // Other access to the same entities does not matter.
        createUserWithRole(USER_WHO_CANNOT_OPEN, baseUser, save(new_(UserRole.class, "ROLE_READ", "Reading").setActive(true)),
                           List.of(UserRole_CanRead_Token.class, UserMaster_OpenMain_MenuItem_CanAccess_Token.class));
    }

    private void createUserWithRole(final String username, final User baseUser, final UserRole role, final List<? extends Class<? extends ISecurityToken>> tokens) {
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.addAssociations(tokens.stream().map(token -> co$Association.new_().setRole(role).setSecurityToken(token)).toList());
        save(new_composite(UserAndRoleAssociation.class, save(newUser(username, baseUser)), role));
    }

    ////////////////////////////////// Operations //////////////////////////////////

    private void signIn(final String username) {
        getInstance(IUserProvider.class).setUser(findUser(username));
    }

    private UserRole role(final String key) {
        return co(UserRole.class).findByKey(key);
    }

    private TgVehicleMake make(final String key) {
        return co(TgVehicleMake.class).findByKey(key);
    }

    /// Returns the messages that [RecentRecordsResource] logs at level `WARN` and above while `action` runs.
    /// Tests log the platform at level `ERROR` only, so the resource has a logger configuration of its own meanwhile.
    ///
    private static List<String> messagesLoggedByRecentRecordsResource(final Runnable action) {
        final var loggerName = RecentRecordsResource.class.getName();
        final var messages = new ArrayList<String>();
        final var appender = new AbstractAppender(RecentRecordsResourceTest.class.getSimpleName(), null, null, true, EMPTY_ARRAY) {
            @Override
            public void append(final LogEvent event) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        final var context = (LoggerContext) getContext(false);
        final var configuration = context.getConfiguration();
        final var loggerConfig = new LoggerConfig(loggerName, Level.WARN, false);
        loggerConfig.addAppender(appender, null, null);
        configuration.addLogger(loggerName, loggerConfig);
        context.updateLoggers();
        try {
            action.run();
        } finally {
            configuration.removeLogger(loggerName);
            context.updateLoggers();
            appender.stop();
        }
        return messages;
    }

    private static String body(final String... records) {
        return Stream.of(records).collect(joining(", ", "{\"records\": [", "]}"));
    }

    /// Returns `count` records: `entity`, followed by records of its type that do not exist.
    ///
    private static String[] records(final AbstractEntity<?> entity, final int count) {
        return Stream.iterate(entity.getId(), id -> id + 1_000_000).limit(count).map(id -> json(entity.getType().getName(), id)).toArray(String[]::new);
    }

    private static String json(final AbstractEntity<?> entity) {
        return json(entity.getType().getName(), entity.getId());
    }

    private static String json(final String type, final Long id) {
        return "{\"type\": \"%s\", \"id\": %s}".formatted(type, id);
    }

    /// Requests `records`, and returns the instance of the successful result.
    ///
    private JsonNode find(final List<? extends AbstractEntity<?>> records) {
        return send(body(records.stream().map(RecentRecordsResourceTest::json).toArray(String[]::new)), webUiConfig).instance();
    }

    /// A response with its result.
    ///
    private record Reply(Status status, JsonNode result) {

        JsonNode instance() {
            assertThat(status).isEqualTo(Status.SUCCESS_OK);
            assertThat(result.path("message").asText()).isEqualTo("Successful");
            assertThat(result.path("instance").isArray()).isTrue();
            return result.path("instance");
        }

    }

    private Reply send(final String body, final IWebUiConfig config) {
        return send(body, new RecentRecordsResourceFactory(config, injector));
    }

    private static Reply send(final String body, final RecentRecordsResourceFactory factory) {
        final var request = new Request(Method.POST, "https://tgdev.com" + RecentRecordsResourceFactory.BINDING_PATH);
        request.setEntity(new StringRepresentation(body, MediaType.APPLICATION_JSON));
        final var response = new Response(request);
        factory.handle(request, response);
        try {
            return new Reply(response.getStatus(), new ObjectMapper().readTree(new GZIPInputStream(response.getEntity().getStream())));
        } catch (final IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    ////////////////////////////////// Inspection //////////////////////////////////

    /// Describes records, e.g. `UserRole ROLE_A: Role A`.
    ///
    private static List<String> describe(final JsonNode instance) {
        return stream(instance)
                .map(record -> "%s %s: %s".formatted(substringAfterLast(substringBefore(record.path("@id").asText(), "#"), "."), record.path("key").asText(), record.path("desc").asText()))
                .toList();
    }

    private static List<Long> ids(final JsonNode instance) {
        return stream(instance).map(record -> record.path("id").asLong()).toList();
    }

    private static Stream<JsonNode> stream(final JsonNode instance) {
        return StreamSupport.stream(instance.spliterator(), false);
    }

}
