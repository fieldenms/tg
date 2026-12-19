package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Inject;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.junit.Before;
import org.junit.Test;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer;
import ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.entity_centre.review.criteria.EnhancedCentreEntityQueryCriteria;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.ui.config.EntityCentreConfig;
import ua.com.fielden.platform.web.centre.CentreConfigUpdater;
import ua.com.fielden.platform.web.centre.CentreConfigUpdaterProducer;
import ua.com.fielden.platform.web.centre.CentreContext;
import ua.com.fielden.platform.web.centre.api.resultset.impl.FunctionalActionKind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static java.lang.System.currentTimeMillis;
import static java.util.Arrays.stream;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.logging.log4j.LogManager.getContext;
import static org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.criteria.generator.impl.CriteriaReflector.critName;
import static ua.com.fielden.platform.criteria.generator.impl.CriteriaReflector.is;
import static ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering.DESCENDING;
import static ua.com.fielden.platform.entity.AbstractEntity.DESC;
import static ua.com.fielden.platform.entity.ActivatableAbstractEntity.ACTIVE;
import static ua.com.fielden.platform.entity.AbstractEntity.VERSION;
import static ua.com.fielden.platform.web.centre.CentreUpdater.*;
import static ua.com.fielden.platform.web.centre.api.resultset.impl.FunctionalActionKind.FRONT;
import static ua.com.fielden.platform.web.centre.api.resultset.impl.FunctionalActionKind.TOP_LEVEL;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.DESKTOP;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.ACTION_KIND_KEY;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.PREVIOUSLY_RUN_DIFF_STRING_KEY;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.WARN_FRONT_ACTION_CRITERIA_IGNORED;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.WARN_FRONT_ACTION_CRITERION_NOT_APPLIED;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.WARN_PREVIOUSLY_RUN_DIFF_STRING_MISSING;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.createCriteriaEntityForContext;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.createCriteriaValidationPrototype;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.createPreviouslyRunCriteriaEntity;
import static ua.com.fielden.platform.web.resources.webui.CriteriaIndication.NONE;
import static ua.com.fielden.platform.web.resources.webui.CriteriaIndication.STALE;
import static ua.com.fielden.platform.web.resources.webui.CriteriaResource.authoriseCriteriaEntity;
import static ua.com.fielden.platform.web.resources.webui.CriteriaResource.createCriteriaIndication;
import static ua.com.fielden.platform.web.resources.webui.CriteriaResource.refreshAndEvictDynamicEntries;
import static ua.com.fielden.platform.web.resources.webui.CriteriaResource.validateCriteriaBeforeRunning;

/// Tests that the PREVIOUSLY_RUN centre is kept by each client as a diff string, independently of other clients (issue #2875).
///
/// A "client" is a browser tab or a device.
/// Each one keeps the diff string of its own last run, and sends it back with refresh, navigate and actions.
/// No PREVIOUSLY_RUN centre is persisted.
///
public class PreviouslyRunDiffStringTest extends AbstractEntityCentreConfigTestCase {

    @Inject private EntityFactory entityFactory;
    @Inject private ISecurityTokenProvider securityTokenProvider;

    /// The authorisation model of the application, which authorises the current user by the security tokens of their roles.
    /// The current user is `UNIT_TEST_USER`, whose role `UNIT_TEST_ROLE` has every security token, unless a test removes one with [#removeAccessTo(Class)].
    ///
    @Inject private IAuthorisationModel authorisationModel;

    private static final String DESC_CRITERION = critName(UserRole.class, DESC);
    private static final String UNSAFE_DESC = "<script> alert(1) </script>";

    private User user;

    @Override
    protected void populateDomain() {
        super.populateDomain();
        save(newUser("USER", null));
        save(newUser("OTHER", null));
    }

    @Before
    public void openDefaultConfiguration() {
        on(DESKTOP);
        user = findUser("USER");
        open(user, empty());
    }

    //////////////////////////////////// Independence of clients ////////////////////////////////////

    @Test
    public void criteria_entities_of_two_clients_represent_their_own_last_runs_whatever_happens_to_FRESH_centre() {
        editDescCriterion("*first*");
        final var firstClientDiffString = run();
        editDescCriterion("*second*");
        final var secondClientDiffString = run();
        editDescCriterion("*edited after both runs*");

        assertEquals("*first*", descCriterionOf(previouslyRunCriteriaEntity(firstClientDiffString).previouslyRunCentre()));
        assertEquals("*second*", descCriterionOf(previouslyRunCriteriaEntity(secondClientDiffString).previouslyRunCentre()));
        assertEquals("*edited after both runs*", descCriterionOf(freshCentre()));
        assertNoPreviouslyRunCentreIsPersisted();
    }

    @Test
    public void criteria_entity_of_a_client_that_has_not_run_the_centre_represents_FRESH_centre() {
        editDescCriterion("*edited*");

        final var criteriaEntity = previouslyRunCriteriaEntity(null);

        assertNull(criteriaEntity.previouslyRunDiffString());
        assertEquals("*edited*", descCriterionOf(criteriaEntity.getCentreDomainTreeMangerAndEnhancer()));
    }

    @Test
    public void previously_run_centre_of_a_client_that_has_not_run_the_centre_is_not_available() {
        final var criteriaEntity = previouslyRunCriteriaEntity(null);

        final var failure = assertThrows(Result.class, criteriaEntity::previouslyRunCentre);

        assertEquals(ERR_PREVIOUSLY_RUN_NOT_AVAILABLE, failure.getMessage());
    }

    //////////////////////////////////// Adjusting the centre ////////////////////////////////////

    @Test
    public void adjusting_the_centre_changes_FRESH_centre_and_the_diff_string_of_the_client() {
        editDescCriterion("*run*");
        final var criteriaEntity = previouslyRunCriteriaEntity(run());
        editDescCriterion("*edited after the run*");

        criteriaEntity.adjustCentre(withPageCapacity(44));

        final var adjustedPreviouslyRunCentre = restore(criteriaEntity.previouslyRunDiffString());
        assertEquals(44, pageCapacityOf(adjustedPreviouslyRunCentre));
        assertEquals("Criteria of the last run must be kept.", "*run*", descCriterionOf(adjustedPreviouslyRunCentre));
        final var freshCentre = freshCentre();
        assertEquals(44, pageCapacityOf(freshCentre));
        assertEquals("Edited criteria must be kept.", "*edited after the run*", descCriterionOf(freshCentre));
        assertNoPreviouslyRunCentreIsPersisted();
    }

    @Test
    public void adjusting_the_centre_of_a_client_that_has_not_run_it_changes_only_FRESH_centre() {
        final var criteriaEntity = previouslyRunCriteriaEntity(null);

        criteriaEntity.adjustCentre(withPageCapacity(44));

        assertNull(criteriaEntity.previouslyRunDiffString());
        assertEquals(44, pageCapacity(user, FRESH_CENTRE_NAME, empty()));
        assertNoPreviouslyRunCentreIsPersisted();
    }

    /// Silent adjusting is what refresh and navigate use for the housekeeping of dynamic columns.
    /// The diff string that they return to the client must carry the same change as FRESH and SAVED centres.
    ///
    @Test
    public void adjusting_the_centre_silently_changes_FRESH_and_SAVED_centres_and_the_diff_string_of_the_client() {
        editDescCriterion("*run*");
        final var criteriaEntity = previouslyRunCriteriaEntity(run());
        editDescCriterion("*edited after the run*");

        criteriaEntity.adjustCentreSilently(withPageCapacity(44));

        final var adjustedPreviouslyRunCentre = restore(criteriaEntity.previouslyRunDiffString());
        assertEquals(44, pageCapacityOf(adjustedPreviouslyRunCentre));
        assertEquals("Criteria of the last run must be kept.", "*run*", descCriterionOf(adjustedPreviouslyRunCentre));
        assertEquals(44, pageCapacity(user, FRESH_CENTRE_NAME, empty()));
        assertEquals(44, pageCapacity(user, SAVED_CENTRE_NAME, empty()));
        assertNoPreviouslyRunCentreIsPersisted();
    }

    @Test
    public void column_widths_go_to_the_diff_string_of_the_client_and_only_they_are_copied_to_FRESH_centre() {
        editDescCriterion("*run*");
        final var criteriaEntity = previouslyRunCriteriaEntity(run());
        editDescCriterion("*edited after the run*");
        final var root = criteriaEntity.getEntityClass();
        final var column = criteriaEntity.previouslyRunCentre().getSecondTick().checkedProperties(root).getFirst();

        criteriaEntity.adjustColumnWidths(centre -> centre.getSecondTick().setWidth(root, column, 345));

        assertEquals(345, restore(criteriaEntity.previouslyRunDiffString()).getSecondTick().getWidth(root, column));
        final var freshCentre = freshCentre();
        assertEquals(345, freshCentre.getSecondTick().getWidth(root, column));
        assertEquals("Only widths must be copied to FRESH centre.", "*edited after the run*", descCriterionOf(freshCentre));
        assertNoPreviouslyRunCentreIsPersisted();
    }

    @Test
    public void column_widths_copy_lastSeen_of_dynamic_columns_to_FRESH_centre_no_later_than_the_current_time_so_that_the_eviction_sweep_works() {
        final var root = UserRole.class;
        final var dynamicColumnKey = "20261218_01";
        // A client may change the diff string, e.g., to a `lastSeen` far in the future.
        final var changedCentre = restore(run());
        changedCentre.getSecondTick().setDynamicWidth(root, dynamicColumnKey, 123);
        changedCentre.getSecondTick().setDynamicLastSeen(root, dynamicColumnKey, Long.MAX_VALUE);
        final var criteriaEntity = previouslyRunCriteriaEntity(createPreviouslyRunDiffString(changedCentre, MI_TYPE, webUiConfig));
        final var column = criteriaEntity.previouslyRunCentre().getSecondTick().checkedProperties(root).getFirst();

        final var millisBefore = currentTimeMillis();
        criteriaEntity.adjustColumnWidths(centre -> centre.getSecondTick().setWidth(root, column, 345));
        final var freshCentre = freshCentre();
        final var millisAfter = currentTimeMillis();

        assertEquals(of(123), freshCentre.getSecondTick().getDynamicWidth(root, dynamicColumnKey));
        final long lastSeen = freshCentre.getSecondTick().getDynamicLastSeen(root, dynamicColumnKey).orElseThrow();
        assertTrue("[%s] must not be later than the current time.".formatted(lastSeen), millisBefore <= lastSeen && lastSeen <= millisAfter);
        // The sweep runs with FRESH centre on every run of the configuration.
        refreshAndEvictDynamicEntries(freshCentre.getSecondTick(), root, tickConsumer -> tickConsumer.accept(freshCentre.getSecondTick()), Set.of());
    }

    @Test
    public void column_widths_of_a_client_that_has_not_run_the_centre_are_not_available_for_change() {
        final var criteriaEntity = previouslyRunCriteriaEntity(null);
        final var root = criteriaEntity.getEntityClass();
        final var column = criteriaEntity.getCentreDomainTreeMangerAndEnhancer().getSecondTick().checkedProperties(root).getFirst();
        final var originalWidth = criteriaEntity.getCentreDomainTreeMangerAndEnhancer().getSecondTick().getWidth(root, column);

        final var failure = assertThrows(
            Result.class,
            () -> criteriaEntity.adjustColumnWidths(centre -> centre.getSecondTick().setWidth(root, column, originalWidth + 345))
        );

        assertEquals(ERR_PREVIOUSLY_RUN_NOT_AVAILABLE, failure.getMessage());
        assertNull(criteriaEntity.previouslyRunDiffString());
        final var freshCentre = freshCentre();
        assertEquals("FRESH centre must not be changed.", originalWidth, freshCentre.getSecondTick().getWidth(root, column));
        assertNoPreviouslyRunCentreIsPersisted();
    }

    //////////////////////////////////// Action contexts ////////////////////////////////////

    @Test
    public void criteria_entity_of_a_front_action_represents_FRESH_centre_even_if_the_client_has_run_the_centre() {
        editDescCriterion("*run*");
        final var previouslyRunDiffString = run();
        editDescCriterion("*edited after the run*");

        final var criteriaEntity = criteriaEntityForContext(user, FRONT, empty(), of(previouslyRunDiffString), empty());

        assertEquals("*edited after the run*", descCriterionOf(criteriaEntity.getCentreDomainTreeMangerAndEnhancer()));
        assertNull(criteriaEntity.previouslyRunDiffString());
    }

    @Test
    public void criteria_entity_of_a_front_action_has_the_criteria_edited_but_not_yet_validated() {
        editDescCriterion("*run*");
        final var previouslyRunDiffString = run();
        editDescCriterion("*validated*");

        final var criteriaEntity = criteriaEntityForContext(user, FRONT, empty(), of(previouslyRunDiffString), of("*typed*"));

        assertEquals("*typed*", criteriaEntity.get(DESC_CRITERION));
        assertEquals("*typed*", descCriterionOf(criteriaEntity.getCentreDomainTreeMangerAndEnhancer()));
        assertEquals("FRESH centre must not be saved.", "*validated*", descCriterionOf(freshCentre()));
    }

    @Test
    public void criteria_entity_of_a_front_action_in_a_tiny_hyperlink_of_another_user_is_created_without_saving_a_configuration() {
        final var other = findUser("OTHER");
        saveAs(open(user, empty()), "NAMED");

        final var criteriaEntity = criteriaEntityForContext(other, FRONT, of("NAMED"), empty(), of("*typed*"));

        assertEquals("*typed*", criteriaEntity.get(DESC_CRITERION));
        assertTrue("No configuration must be saved for the user who opens the link.", configsOf(other).isEmpty());
    }

    @Test
    public void criteria_entity_of_a_front_action_with_an_invalid_edit_is_created_but_querying_it_fails_with_its_validation_result() {
        final var criteriaEntity = criteriaEntityForContext(user, FRONT, empty(), empty(), of(UNSAFE_DESC));

        final var validationResult = criteriaEntity.isValid();
        assertFalse(validationResult.isSuccessful());
        assertEquals(validationResult.getMessage(), assertThrows(Result.class, criteriaEntity::createQuery).getMessage());
        assertEquals(validationResult.getMessage(), assertThrows(Result.class, () -> criteriaEntity.getPage(0, 1)).getMessage());
    }

    @Test
    public void front_action_whose_context_has_a_criterion_that_no_longer_exists_gets_the_other_criteria_of_its_context() {
        // A context names a criterion by its meta-values, by its value, and as a touched property if it was edited.
        // A client sends meta-values for every criterion, so the context also names `desc`, which exists, in all three places.
        final var removedCriterion = "removedCriterion";
        final var removedCriterionValue = critName(UserRole.class, removedCriterion);
        final var criteriaEntity = new AtomicReference<EnhancedCentreEntityQueryCriteria<?, ?>>();

        final var messages = messagesLoggedByCentreResourceUtils(() -> criteriaEntity.set(criteriaEntityForContext(
            user,
            FRONT,
            empty(),
            empty(),
            of("*typed*"),
            Map.of(DESC, Map.of("orNull", true), removedCriterion, Map.of("orNull", true)),
            Map.of(
                removedCriterionValue, Map.of("val", "*removed*", "origVal", ""),
                "@@touchedProps", List.of(DESC_CRITERION, removedCriterionValue)
            )
        )));

        final var centre = criteriaEntity.get().getCentreDomainTreeMangerAndEnhancer();
        assertEquals("The value of the criterion that exists must be applied.", "*typed*", descCriterionOf(centre));
        assertEquals("The meta-values of the criterion that exists must be applied.", true, centre.getFirstTick().getOrNull(UserRole.class, DESC));
        final var ignoredCriteria = new TreeSet<>(Set.of(removedCriterion, removedCriterionValue));
        assertEquals(
            List.of(WARN_FRONT_ACTION_CRITERIA_IGNORED.formatted(MI_TYPE.getSimpleName(), user.getKey(), ignoredCriteria)),
            messages
        );
    }

    @Test
    public void front_action_whose_context_has_a_value_that_cannot_be_assigned_to_its_criterion_gets_the_other_criteria_of_its_context() {
        // FRESH centre has a value of the criterion other than its default, `true`.
        open(user, empty()).adjustCentre(centre -> centre.getFirstTick().setValue(UserRole.class, ACTIVE, false));
        // The criterion has the same name, but the stored value does not fit its type, e.g., because the type changed since.
        final var activeCriterionValue = is(critName(UserRole.class, ACTIVE));
        final var criteriaEntity = new AtomicReference<EnhancedCentreEntityQueryCriteria<?, ?>>();

        final var messages = messagesLoggedByCentreResourceUtils(() -> criteriaEntity.set(criteriaEntityForContext(
            user,
            FRONT,
            empty(),
            empty(),
            of("*typed*"),
            Map.of(),
            Map.of(activeCriterionValue, Map.of("val", "yes", "origVal", ""))
        )));

        final var centre = criteriaEntity.get().getCentreDomainTreeMangerAndEnhancer();
        assertEquals("The other criteria must be applied.", "*typed*", descCriterionOf(centre));
        assertEquals("The criterion must keep its value of FRESH centre.", false, centre.getFirstTick().getValue(UserRole.class, ACTIVE));
        assertEquals(
            List.of(WARN_FRONT_ACTION_CRITERION_NOT_APPLIED.formatted(activeCriterionValue, MI_TYPE.getSimpleName(), user.getKey())),
            messages
        );
    }

    @Test
    public void context_with_a_diff_string_of_invalid_criteria_is_created_but_querying_them_fails_with_their_validation_result() {
        final var criteriaEntity = criteriaEntityForContext(user, TOP_LEVEL, empty(), of(diffStringOfInvalidCriteria()), empty());

        final var validationResult = criteriaEntity.isValid();
        assertFalse(validationResult.isSuccessful());
        assertEquals(validationResult.getMessage(), assertThrows(Result.class, criteriaEntity::createQuery).getMessage());
        assertEquals(validationResult.getMessage(), assertThrows(Result.class, () -> criteriaEntity.getPage(0, 1)).getMessage());
    }

    @Test
    public void context_without_a_diff_string_of_invalid_FRESH_criteria_is_created_but_querying_them_fails_with_their_validation_result() {
        editDescCriterion(UNSAFE_DESC);
        final var criteriaEntity = criteriaEntityForContext(user, TOP_LEVEL, empty(), empty(), empty());

        final var validationResult = criteriaEntity.isValid();
        assertFalse("Invalid FRESH centre is expected.", validationResult.isSuccessful());
        assertEquals(validationResult.getMessage(), assertThrows(Result.class, criteriaEntity::createQuery).getMessage());
        assertEquals(validationResult.getMessage(), assertThrows(Result.class, () -> criteriaEntity.getPage(0, 1)).getMessage());
    }

    @Test
    public void querying_criteria_of_a_context_without_a_diff_string_warns_that_reloading_the_application_should_help() {
        final var criteriaEntity = criteriaEntityForContext(user, TOP_LEVEL, empty(), empty(), empty());

        final var warning = WARN_PREVIOUSLY_RUN_DIFF_STRING_MISSING.formatted(TOP_LEVEL.name(), MI_TYPE.getSimpleName(), user.getKey());
        assertEquals(List.of(warning), messagesLoggedByCentreResourceUtils(criteriaEntity::createQuery));
    }

    @Test
    public void querying_criteria_of_a_context_with_a_diff_string_logs_no_warning() {
        final var criteriaEntity = criteriaEntityForContext(user, TOP_LEVEL, empty(), of(run()), empty());

        assertEquals(List.of(), messagesLoggedByCentreResourceUtils(criteriaEntity::createQuery));
    }

    @Test
    public void criteria_entity_of_any_other_action_represents_the_last_run_of_the_client() {
        editDescCriterion("*run*");
        final var previouslyRunDiffString = run();
        editDescCriterion("*validated*");

        stream(FunctionalActionKind.values()).filter(actionKind -> actionKind != FRONT).forEach(actionKind -> {
            final var criteriaEntity = criteriaEntityForContext(user, actionKind, empty(), of(previouslyRunDiffString), of("*typed*"));

            assertEquals(actionKind.name(), "*run*", descCriterionOf(criteriaEntity.getCentreDomainTreeMangerAndEnhancer()));
            assertEquals(actionKind.name(), previouslyRunDiffString, criteriaEntity.previouslyRunDiffString());
        });
    }

    @Test
    public void own_tiny_hyperlink_without_a_diff_string_restores_FRESH_centre_of_the_user() {
        editDescCriterion("*validated*");
        // The link was created after a run with the same criteria, so the last run and FRESH centre agree.
        run();

        final var criteriaEntity = criteriaEntityForContext(user, TOP_LEVEL, empty(), empty(), empty());

        assertEquals("*validated*", descCriterionOf(criteriaEntity.getCentreDomainTreeMangerAndEnhancer()));
    }

    @Test
    public void tiny_hyperlink_of_another_user_without_a_diff_string_restores_the_default_centre_without_saving_a_configuration() {
        final var other = findUser("OTHER");
        saveAs(open(user, empty()), "NAMED");
        editDescCriterion(user, of("NAMED"), "*named*");

        final var criteriaEntity = criteriaEntityForContext(other, TOP_LEVEL, of("NAMED"), empty(), empty());

        final var restoredDesc = descCriterionOf(criteriaEntity.getCentreDomainTreeMangerAndEnhancer());
        assertNotEquals("*named*", restoredDesc);
        assertEquals(descCriterionOf(getDefaultCentre(MI_TYPE, webUiConfig)), restoredDesc);
        assertTrue("No configuration must be saved for the user who opens the link.", configsOf(other).isEmpty());
    }

    @Test
    public void tiny_hyperlink_of_another_user_without_a_diff_string_restores_FRESH_centre_of_the_same_title_of_the_opener() {
        final var other = findUser("OTHER");
        saveAs(open(user, empty()), "NAMED");
        editDescCriterion(user, of("NAMED"), "*named*");
        saveAs(open(other, empty()), "NAMED");
        editDescCriterion(other, of("NAMED"), "*named by other*");

        final var criteriaEntity = criteriaEntityForContext(other, TOP_LEVEL, of("NAMED"), empty(), empty());

        assertEquals("*named by other*", descCriterionOf(criteriaEntity.getCentreDomainTreeMangerAndEnhancer()));
    }

    //////////////////////////////////// Refresh and navigate ////////////////////////////////////

    @Test
    public void criteria_restored_from_a_diff_string_on_refresh_pass_validation_and_authorisation() {
        editDescCriterion("*run*");
        final var criteriaEntity = criteriaEntityRestoredOnRefresh(run());

        final var result = validateCriteriaBeforeRunning(criteriaEntity, authorisationModel, securityTokenProvider);

        assertTrue(result.isSuccessful());
    }

    @Test
    public void criteria_restored_from_a_diff_string_on_refresh_fail_with_their_validation_result_if_invalid() {
        final var editedFreshCentre = freshCentre();
        editedFreshCentre.getFirstTick().setValue(UserRole.class, DESC, UNSAFE_DESC);
        final var criteriaEntity = criteriaEntityRestoredOnRefresh(createPreviouslyRunDiffString(editedFreshCentre, MI_TYPE, webUiConfig));

        final var result = validateCriteriaBeforeRunning(criteriaEntity, authorisationModel, securityTokenProvider);

        assertFalse(result.isSuccessful());
        assertEquals(criteriaEntity.isValid().getMessage(), result.getMessage());
    }

    @Test
    public void valid_criteria_restored_from_a_diff_string_on_refresh_fail_authorisation_if_access_to_the_centre_is_not_permitted() {
        editDescCriterion("*run*");
        final var previouslyRunDiffString = run();
        // The role of the user loses access to the centre after the run.
        // The centre is in the main menu, so access to it is granted by the access token of its menu item.
        final var menuItemAccessToken = securityTokenProvider.getTokenByName(MI_TYPE.getSimpleName() + "_MainMenuCanAccess_Token").orElseThrow();
        removeAccessTo(menuItemAccessToken);
        final var criteriaEntity = criteriaEntityRestoredOnRefresh(previouslyRunDiffString);

        final var result = validateCriteriaBeforeRunning(criteriaEntity, authorisationModel, securityTokenProvider);

        final var denial = authorisationModel.authorise(menuItemAccessToken).getMessage();
        assertFalse(result.isSuccessful());
        assertEquals(denial, result.getMessage());
        assertEquals(denial, authoriseCriteriaEntity(criteriaEntity, authorisationModel, securityTokenProvider).getMessage());
    }

    //////////////////////////////////// Criteria indication ////////////////////////////////////

    @Test
    public void criteria_are_stale_only_against_the_last_run_of_the_client() {
        final var firstClientDiffString = run();
        final var root = previouslyRunCriteriaEntity(null).getEntityClass();
        final var freshCentre = open(user, empty()).adjustCentre(centre -> {
            final var criterion = centre.getFirstTick().checkedProperties(root).getFirst();
            centre.getFirstTick().setOrNull(root, criterion, true);
        });
        final var secondClientDiffString = createPreviouslyRunDiffString(freshCentre, MI_TYPE, webUiConfig);

        assertEquals(STALE, indicationFor(firstClientDiffString, freshCentre));
        assertNotEquals(STALE, indicationFor(secondClientDiffString, freshCentre));
        assertEquals("No indication if the centre has not been run in the client.", NONE, indicationFor(null, freshCentre));
    }

    //////////////////////////////////// Customise Columns ////////////////////////////////////

    @Test
    public void customise_columns_returns_the_diff_string_of_the_last_run_with_the_new_sorting_and_page_capacity_for_refresh() {
        editDescCriterion("*run*");
        final var previouslyRunDiffString = run();
        editDescCriterion("*edited after the run*");

        final var customised = customiseColumns(
            previouslyRunDiffString,
            empty(),
            withSorting("this:desc").andThen(action -> action.setPageCapacity(44))
        );

        assertTrue("The results must be queried again.", customised.isTriggerRerun());
        final var customisedDiffString = customised.getPreviouslyRunDiffString();
        final var refreshed = criteriaEntityRestoredOnRefresh(customisedDiffString);
        assertTrue(validateCriteriaBeforeRunning(refreshed, authorisationModel, securityTokenProvider).isSuccessful());
        final var refreshedCentre = refreshed.getCentreDomainTreeMangerAndEnhancer();
        assertEquals("Criteria of the last run must be kept.", "*run*", descCriterionOf(refreshedCentre));
        assertEquals(DESCENDING, firstOrderingOf(refreshedCentre));
        assertEquals(44, pageCapacityOf(refreshedCentre));
        final var freshCentre = freshCentre();
        assertEquals("Edited criteria must be kept.", "*edited after the run*", descCriterionOf(freshCentre));
        assertEquals(DESCENDING, firstOrderingOf(freshCentre));
        assertEquals(44, pageCapacityOf(freshCentre));
        assertEquals("Criteria edited after the run must stay stale.", STALE, indicationFor(customisedDiffString, freshCentre));
        assertNoPreviouslyRunCentreIsPersisted();
    }

    @Test
    public void customise_columns_in_a_client_keeps_its_last_run_whatever_another_client_runs() {
        editDescCriterion("*first*");
        final var firstClientDiffString = run();
        editDescCriterion("*second*");
        // The second client runs the centre with its criteria, which are also in FRESH centre now.
        run();

        final var customised = customiseColumns(firstClientDiffString, empty(), withSorting("this:desc"));

        final var refreshed = criteriaEntityRestoredOnRefresh(customised.getPreviouslyRunDiffString());
        final var refreshedCentre = refreshed.getCentreDomainTreeMangerAndEnhancer();
        assertEquals("Criteria of the last run of the first client must be kept.", "*first*", descCriterionOf(refreshedCentre));
        assertEquals(DESCENDING, firstOrderingOf(refreshedCentre));
    }

    @Test
    public void adjusting_the_centre_works_in_a_context_whose_criteria_became_invalid_after_the_run() {
        final var criteriaEntity = criteriaEntityForContext(user, TOP_LEVEL, empty(), of(diffStringOfInvalidCriteria()), empty());

        criteriaEntity.adjustCentre(withPageCapacity(44));

        assertEquals(44, pageCapacityOf(restore(criteriaEntity.previouslyRunDiffString())));
        assertEquals(44, pageCapacityOf(freshCentre()));
    }

    @Test
    public void customise_columns_reports_whether_the_configuration_has_unsaved_changes_also_when_the_results_are_queried_again() {
        final var saveAsName = of("NAMED");
        saveAs(open(user, empty()), saveAsName.get());
        final var previouslyRunDiffString = run(saveAsName);

        final var resorted = customiseColumns(previouslyRunDiffString, saveAsName, withSorting("this:desc"));

        assertTrue("The results must be queried again.", resorted.isTriggerRerun());
        assertTrue("SAVE must be enabled after the sorting is changed.", resorted.isCentreDirty());

        final var sortedBack = customiseColumns(resorted.getPreviouslyRunDiffString(), saveAsName, withSorting("this:asc"));

        assertTrue("The results must be queried again.", sortedBack.isTriggerRerun());
        assertFalse("SAVE must be disabled after the sorting is changed back.", sortedBack.isCentreDirty());
    }

    //////////////////////////////////// Utilities ////////////////////////////////////

    /// Runs the default configuration in a client with the criteria and settings of FRESH centre.
    /// Returns the diff string that the client receives and keeps.
    ///
    private String run() {
        return run(empty());
    }

    /// Runs the configuration with `saveAsName` in a client with the criteria and settings of its FRESH centre.
    /// Returns the diff string that the client receives and keeps.
    ///
    private String run(final Optional<String> saveAsName) {
        final var freshCentre = updateCentre(user, MI_TYPE, FRESH_CENTRE_NAME, saveAsName, webUiConfig, coFinder);
        return createPreviouslyRunDiffString(freshCentre, MI_TYPE, webUiConfig);
    }

    /// Runs the default configuration with unsafe HTML in its `desc` criterion, which makes the criteria invalid.
    /// Returns the diff string that the client keeps, as if the criteria became invalid after the run.
    ///
    private String diffStringOfInvalidCriteria() {
        final var editedFreshCentre = freshCentre();
        editedFreshCentre.getFirstTick().setValue(UserRole.class, DESC, UNSAFE_DESC);
        return createPreviouslyRunDiffString(editedFreshCentre, MI_TYPE, webUiConfig);
    }

    /// Applies `customisation` in Customise Columns of the configuration with `saveAsName`.
    /// It is applied in a client that keeps `previouslyRunDiffString`.
    /// This is what APPLY does.
    /// The action is produced for the context of the client, customised, and saved by its companion.
    /// Returns the saved action, which the client receives.
    ///
    private CentreConfigUpdater customiseColumns(
        final String previouslyRunDiffString,
        final Optional<String> saveAsName,
        final Consumer<CentreConfigUpdater> customisation
    ) {
        final var userProvider = getInstance(IUserProvider.class);
        final var currentUser = userProvider.getUser();
        // The companion restores the criteria entity for the current user.
        userProvider.setUser(user);
        try {
            final var producer = getInstance(CentreConfigUpdaterProducer.class);
            producer.setContext(new CentreContext<AbstractEntity<?>, AbstractEntity<?>>().setSelectionCrit(
                criteriaEntityForContext(user, TOP_LEVEL, saveAsName, of(previouslyRunDiffString), empty())
            ));
            final var action = producer.newEntity();
            customisation.accept(action);
            return co$(CentreConfigUpdater.class).save(action);
        } finally {
            userProvider.setUser(currentUser);
        }
    }

    private static Consumer<CentreConfigUpdater> withSorting(final String sortingVal) {
        return action -> action.setSortingVals(List.of(sortingVal));
    }

    /// Creates the criteria entity of the default configuration, as it is restored for a centre context sent by a client.
    ///
    private EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> previouslyRunCriteriaEntity(
        final String previouslyRunDiffString
    ) {
        return createPreviouslyRunCriteriaEntity(
            previouslyRunDiffString,
            coFinder,
            critGenerator,
            MI_TYPE,
            empty(),
            user,
            webUiConfig,
            sharingModel
        );
    }

    /// Returns the messages that `CentreResourceUtils` logs while `action` runs.
    ///
    private static List<String> messagesLoggedByCentreResourceUtils(final Runnable action) {
        final var loggerName = CentreResourceUtils.class.getName();
        final var messages = new ArrayList<String>();
        final var appender = new AbstractAppender(PreviouslyRunDiffStringTest.class.getSimpleName(), null, null, true, EMPTY_ARRAY) {
            @Override
            public void append(final LogEvent event) {
                if (loggerName.equals(event.getLoggerName())) {
                    messages.add(event.getMessage().getFormattedMessage());
                }
            }
        };
        appender.start();
        final var loggerConfig = ((LoggerContext) getContext(false)).getConfiguration().getLoggerConfig(loggerName);
        loggerConfig.addAppender(appender, null, null);
        try {
            action.run();
        } finally {
            loggerConfig.removeAppender(appender.getName());
            appender.stop();
        }
        return messages;
    }

    /// Creates the criteria entity that `opener` gets for the context of an action of `actionKind`.
    /// The context is of the configuration with `saveAsName`, and keeps `maybePreviouslyRunDiffString` if present.
    /// Such a context is sent by a client, or kept in a tiny hyperlink.
    ///
    /// Its modifications holder carries `maybeTypedDesc`, if present, as an unvalidated edit of the `desc` criterion.
    ///
    private EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> criteriaEntityForContext(
        final User opener,
        final FunctionalActionKind actionKind,
        final Optional<String> saveAsName,
        final Optional<String> maybePreviouslyRunDiffString,
        final Optional<String> maybeTypedDesc
    ) {
        return criteriaEntityForContext(opener, actionKind, saveAsName, maybePreviouslyRunDiffString, maybeTypedDesc, Map.of(), Map.of());
    }

    /// Creates the criteria entity as the overload without `metaValues` and `otherEntries` does.
    /// The modifications holder of the context also carries `metaValues` of criteria, and `otherEntries`.
    /// The latter are, e.g., values of criteria under their names in the criteria entity, or `@@touchedProps`.
    ///
    private EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> criteriaEntityForContext(
        final User opener,
        final FunctionalActionKind actionKind,
        final Optional<String> saveAsName,
        final Optional<String> maybePreviouslyRunDiffString,
        final Optional<String> maybeTypedDesc,
        final Map<String, ?> metaValues,
        final Map<String, ?> otherEntries
    ) {
        final var modifHolder = new HashMap<String, Object>(Map.of(VERSION, 0, "@@metaValues", metaValues));
        modifHolder.putAll(otherEntries);
        maybeTypedDesc.ifPresent(typedDesc -> modifHolder.put(DESC_CRITERION, Map.of("val", typedDesc, "origVal", "")));
        final var customObject = new HashMap<String, Object>(Map.of(
            "@@miType", MI_TYPE.getName(),
            "@@saveAsName", saveAsName.orElse(""),
            ACTION_KIND_KEY, actionKind.name()
        ));
        maybePreviouslyRunDiffString.ifPresent(diffString -> customObject.put(PREVIOUSLY_RUN_DIFF_STRING_KEY, diffString));
        final var centreContextHolder = new_(CentreContextHolder.class).setModifHolder(modifHolder).setCustomObject(customObject);
        return createCriteriaEntityForContext(
            centreContextHolder,
            coFinder,
            opener,
            critGenerator,
            webUiConfig,
            entityFactory,
            sharingModel
        );
    }

    /// Creates the criteria entity that refresh and navigate restore from `previouslyRunDiffString`.
    /// This is what `CriteriaResource.put` does.
    ///
    private EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> criteriaEntityRestoredOnRefresh(
        final String previouslyRunDiffString
    ) {
        return createCriteriaValidationPrototype(
            MI_TYPE,
            empty(),
            restore(previouslyRunDiffString),
            coFinder,
            critGenerator,
            0L,
            user,
            webUiConfig,
            sharingModel
        );
    }

    private ICentreDomainTreeManagerAndEnhancer restore(final String previouslyRunDiffString) {
        return restorePreviouslyRunCentre(previouslyRunDiffString, MI_TYPE, webUiConfig, coFinder);
    }

    private CriteriaIndication indicationFor(final String previouslyRunDiffString, final ICentreDomainTreeManagerAndEnhancer freshCentre) {
        return createCriteriaIndication(previouslyRunDiffString, freshCentre, MI_TYPE, empty(), user, coFinder, webUiConfig);
    }

    /// Changes the `desc` criterion in FRESH centre of the default configuration of `user`.
    /// This is what a client does when its selection criteria are edited.
    ///
    private void editDescCriterion(final String value) {
        editDescCriterion(user, empty(), value);
    }

    /// Changes the `desc` criterion in FRESH centre of the configuration of `owner` with `saveAsName`.
    ///
    private void editDescCriterion(final User owner, final Optional<String> saveAsName, final String value) {
        open(owner, saveAsName).adjustCentre(centre -> centre.getFirstTick().setValue(UserRole.class, DESC, value));
    }

    private List<EntityCentreConfig> configsOf(final User owner) {
        return allConfigs().stream().filter(config -> owner.getKey().equals(config.getOwner().getKey())).toList();
    }

    private ICentreDomainTreeManagerAndEnhancer freshCentre() {
        return updateCentre(user, MI_TYPE, FRESH_CENTRE_NAME, empty(), webUiConfig, coFinder);
    }

    private static Object descCriterionOf(final ICentreDomainTreeManagerAndEnhancer centre) {
        return centre.getFirstTick().getValue(UserRole.class, DESC);
    }

    private static int pageCapacityOf(final ICentreDomainTreeManagerAndEnhancer centre) {
        return centre.getSecondTick().getPageCapacity();
    }

    private static Ordering firstOrderingOf(final ICentreDomainTreeManagerAndEnhancer centre) {
        return centre.getSecondTick().orderedProperties(UserRole.class).getFirst().getValue();
    }

    /// Removes `token` from `UNIT_TEST_ROLE`, the role of the current user.
    /// This is what unticking the token for the role in the security matrix does.
    ///
    private void removeAccessTo(final Class<? extends ISecurityToken> token) {
        final SecurityRoleAssociationCo co$ = co$(SecurityRoleAssociation.class);
        co$.removeAssociations(Set.of(
            co$.new_()
                .setRole(co(UserRole.class).findByKey(UNIT_TEST_ROLE))
                .setSecurityToken(token)
        ));
    }

    private void assertNoPreviouslyRunCentreIsPersisted() {
        allConfigs().forEach(config -> assertFalse(
            "No PREVIOUSLY_RUN centre must be persisted, but [%s] is.".formatted(config.getTitle()),
            config.getTitle().contains("PREVIOUSLY_RUN")
        ));
    }

}
