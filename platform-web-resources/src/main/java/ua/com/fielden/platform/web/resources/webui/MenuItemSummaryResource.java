package ua.com.fielden.platform.web.resources.webui;

import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Status;
import org.restlet.representation.Representation;
import org.restlet.resource.Get;
import ua.com.fielden.platform.criteria.generator.ICriteriaGenerator;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.entity_centre.review.criteria.EnhancedCentreEntityQueryCriteria;
import ua.com.fielden.platform.eql.retrieval.QueryTimeBudget;
import ua.com.fielden.platform.eql.retrieval.exceptions.QueryTimeBudgetExceededException;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.utils.Pair;
import ua.com.fielden.platform.utils.StreamUtils;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.centre.HomeSummary;
import ua.com.fielden.platform.web.centre.ICentreConfigSharingModel;
import ua.com.fielden.platform.web.centre.PreferredCentreReader;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.google.common.base.Throwables.getCausalChain;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.toSet;
import static ua.com.fielden.platform.entity_centre.review.criteria.EntityQueryCriteriaUtils.isPropertyAuthorised;
import static ua.com.fielden.platform.error.Result.failuref;
import static ua.com.fielden.platform.error.Result.successful;
import static ua.com.fielden.platform.reflection.AnnotationReflector.getPropertyAnnotation;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.determinePropertyType;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.stripIfNeeded;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;
import static ua.com.fielden.platform.security.tokens.TokenUtils.ERR_TOKEN_NOT_FOUND;
import static ua.com.fielden.platform.security.tokens.TokenUtils.findToken;
import static ua.com.fielden.platform.web.centre.PreferredCentreReader.readPreferredCentre;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.complementCriteriaEntityBeforeRunning;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.createCriteriaValidationPrototype;
import static ua.com.fielden.platform.web.resources.webui.CriteriaResource.authoriseCriteriaEntity;
import static ua.com.fielden.platform.web.utils.WebUiResourceUtils.handleUndesiredExceptions;

/// Provides the values for the Home card of a main menu item: the number of entities that match the criteria of its centre, and the summaries of the centre that are marked for Home.
///
/// The values are computed for the configuration that the centre would open with, see [PreferredCentreReader].
/// Neither the entities are retrieved, nor any of the saved state of the centre is changed, including its last run.
/// Requests are independent of each other and idempotent, so a client may repeat and abandon them, and may issue several at a time.
/// The values are not cached by the server.
///
/// The instance of a successful [Result] is a map with keys [#KEY_ITEM_TYPE], [#KEY_CONFIG_TITLE], and either [#KEY_COUNT], [#KEY_SUMMARIES] and [#KEY_MIN_AUTO_REFRESH_INTERVAL], or [#KEY_NO_VALUES_REASON] and [#KEY_NO_VALUES_MESSAGE].
/// The latter is for the expected situations in which there are no values to show, see [NoValuesReason].
/// Errors result in an unsuccessful [Result] with the respective status code.
///
/// Access is authorised by the access token of the menu item, and so are the queries, as for running the centre (see [CriteriaResource#authoriseCriteriaEntity]).
/// Summaries of columns that the user may not read are left out.
///
public class MenuItemSummaryResource extends AbstractWebResource {

    public static final String ERR_NOT_A_MENU_ITEM = "There is no item [%s] in the main menu.";

    /// The type that identifies the menu item.
    public static final String KEY_ITEM_TYPE = "itemType";
    /// The title of the configuration that the values are computed for; `null` for the default configuration, and where no configuration was read.
    public static final String KEY_CONFIG_TITLE = "configTitle";
    /// The number of matching entities.
    public static final String KEY_COUNT = "count";
    /// A list of summaries to be shown in the order of the list, each a map with the keys below.
    /// It is empty for a centre without summaries, for which the number of matching entities is to be shown.
    public static final String KEY_SUMMARIES = "summaries";
    /// The minimum interval in seconds between automatic refreshes of the centre (see [EntityCentre#minAutoRefreshInterval()]), which applies to its Home card too; `null` if the centre does not have one.
    public static final String KEY_MIN_AUTO_REFRESH_INTERVAL = "minAutoRefreshInterval";

    /// The name of the summary property.
    public static final String KEY_ALIAS = "alias";
    /// The first part of the label; `null` if [#KEY_TITLE] is the whole label, see [HomeSummary].
    public static final String KEY_COLUMN_TITLE = "columnTitle";
    /// The second part of the label.
    public static final String KEY_TITLE = "title";
    /// The tooltip; `null` if there is none.
    public static final String KEY_DESC = "desc";
    /// The value, serialised as the value of a property of the respective type.
    /// Together with the type and the scale, this is what a client needs to format it as in the summary row of the centre.
    public static final String KEY_VALUE = "value";
    /// The simple name of the type of the value, e.g., `Money`.
    public static final String KEY_TYPE = "type";
    /// The number of decimal digits to show and the precision; `null` where the default applies.
    public static final String KEY_SCALE = "scale", KEY_PRECISION = "precision";

    /// One of [NoValuesReason].
    public static final String KEY_NO_VALUES_REASON = "noValuesReason";
    /// An explanation of the reason that can be shown to the user.
    public static final String KEY_NO_VALUES_MESSAGE = "noValuesMessage";

    private final String itemType;
    private final Duration queryTimeBudget;
    private final IWebUiConfig webUiConfig;
    private final RestServerUtil restUtil;
    private final ICompanionObjectFinder companionFinder;
    private final ICriteriaGenerator critGenerator;
    private final EntityFactory entityFactory;
    private final IUserProvider userProvider;
    private final ICentreConfigSharingModel sharingModel;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;

    /// The reasons for a card to show no values, other than an error.
    ///
    public enum NoValuesReason {
        /// The menu item opens a view other than an entity centre.
        NO_CENTRE("This view has no summaries."),
        /// The user has no access to the menu item, or to a property used in the criteria.
        ACCESS_DENIED("Access is denied."),
        /// The criteria are not valid, e.g., a required criterion is missing.
        INVALID_CRITERIA("Selection criteria are not valid."),
        /// The data of the centre are generated for the user upon running, which would replace the data of the last run.
        GENERATED_DATA("The data of this view are generated upon running it."),
        /// The values could not be computed within the budget for the time of queries.
        TIME_BUDGET_EXCEEDED("The summaries take too long to compute.");

        private final String defaultMessage;

        NoValuesReason(final String defaultMessage) {
            this.defaultMessage = defaultMessage;
        }
    }

    public MenuItemSummaryResource(
            final String itemType,
            final Duration queryTimeBudget,
            final IWebUiConfig webUiConfig,
            final RestServerUtil restUtil,
            final ICompanionObjectFinder companionFinder,
            final ICriteriaGenerator critGenerator,
            final EntityFactory entityFactory,
            final IUserProvider userProvider,
            final ICentreConfigSharingModel sharingModel,
            final IAuthorisationModel authorisationModel,
            final ISecurityTokenProvider securityTokenProvider,
            final IDeviceProvider deviceProvider,
            final IDates dates,
            final Context context,
            final Request request,
            final Response response)
    {
        super(context, request, response, deviceProvider, dates);
        this.itemType = itemType;
        this.queryTimeBudget = queryTimeBudget;
        this.webUiConfig = webUiConfig;
        this.restUtil = restUtil;
        this.companionFinder = companionFinder;
        this.critGenerator = critGenerator;
        this.entityFactory = entityFactory;
        this.userProvider = userProvider;
        this.sharingModel = sharingModel;
        this.authorisationModel = authorisationModel;
        this.securityTokenProvider = securityTokenProvider;
    }

    @Get
    @Override
    public Representation get() {
        return handleUndesiredExceptions(getResponse(), () -> {
            final var maybeMenuItemType = findMenuItemType();
            if (maybeMenuItemType.isEmpty()) {
                getResponse().setStatus(Status.CLIENT_ERROR_NOT_FOUND);
                return restUtil.errorJSONRepresentation(failuref(ERR_NOT_A_MENU_ITEM, itemType));
            }
            return restUtil.resultJSONRepresentation(successful(computeValues(maybeMenuItemType.get())));
        }, restUtil);
    }

    /// Finds the type with simple name [#itemType], which identifies an item of the desktop or the mobile main menu.
    ///
    private Optional<Class<?>> findMenuItemType() {
        return StreamUtils.concat(webUiConfig.configDesktopMainMenu().streamMenuItemTokenSpecs(), webUiConfig.configMobileMainMenu().streamMenuItemTokenSpecs())
                .<Class<?>>map(MainMenuItemTokenSpec::itemType)
                .filter(type -> type.getSimpleName().equals(itemType))
                .findFirst();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> computeValues(final Class<?> menuItemType) {
        final var accessResult = findToken(itemType, MAIN_MENU_ITEM_ACCESS, securityTokenProvider)
                .map(authorisationModel::authorise)
                .orElseGet(() -> failuref(ERR_TOKEN_NOT_FOUND, MAIN_MENU_ITEM_ACCESS, itemType));
        if (!accessResult.isSuccessful()) {
            return noValues(NoValuesReason.ACCESS_DENIED, accessResult, Optional.empty());
        }

        final var centre = (EntityCentre<AbstractEntity<?>>) webUiConfig.getCentres().get(menuItemType);
        if (centre == null) {
            return noValues(NoValuesReason.NO_CENTRE);
        }
        if (centre.getGeneratorTypes().isPresent()) {
            return noValues(NoValuesReason.GENERATED_DATA);
        }
        return computeValues(centre);
    }

    private Map<String, Object> computeValues(final EntityCentre<AbstractEntity<?>> centre) {
        final var user = userProvider.getUser();
        final var miType = centre.getMenuItemType();
        final var preferredCentre = readPreferredCentre(user, miType, webUiConfig, companionFinder, sharingModel);
        final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ?> criteria = createCriteriaValidationPrototype(
                miType, preferredCentre.saveAsName(), preferredCentre.centre(), companionFinder, critGenerator, -1L, user, webUiConfig, sharingModel);

        // The same checks, and in the same order, as for running the centre.
        final var validationResult = criteria.isValid();
        if (!validationResult.isSuccessful()) {
            return noValues(NoValuesReason.INVALID_CRITERIA, validationResult, preferredCentre.saveAsName());
        }
        final var authorisationResult = authoriseCriteriaEntity(criteria, authorisationModel, securityTokenProvider);
        if (!authorisationResult.isSuccessful()) {
            return noValues(NoValuesReason.ACCESS_DENIED, authorisationResult, preferredCentre.saveAsName());
        }

        final var summaries = centre.homeSummaries(property -> isPropertyAuthorised(centre.getEntityType(), property));
        complementCriteriaEntityBeforeRunning(criteria, webUiConfig, companionFinder, user, critGenerator, entityFactory, entityFactory.newEntity(CentreContextHolder.class), sharingModel);
        final Pair<Integer, AbstractEntity<?>> countAndSummary;
        try {
            countAndSummary = QueryTimeBudget.callWithin(queryTimeBudget, () -> criteria.countWithSummaries(summaries.stream().map(HomeSummary::alias).collect(toSet()), centre.maybeCountOfAllRecordsAlias()));
        } catch (final RuntimeException ex) {
            if (getCausalChain(ex).stream().anyMatch(QueryTimeBudgetExceededException.class::isInstance)) {
                return noValues(NoValuesReason.TIME_BUDGET_EXCEEDED, successful(), preferredCentre.saveAsName());
            }
            throw ex;
        }

        final var values = mkValues(preferredCentre.saveAsName());
        values.put(KEY_COUNT, countAndSummary.getKey());
        values.put(KEY_SUMMARIES, summaries.stream().map(summary -> toMap(summary, criteria.getManagedType(), countAndSummary.getValue())).toList());
        values.put(KEY_MIN_AUTO_REFRESH_INTERVAL, centre.minAutoRefreshInterval().orElse(null));
        return values;
    }

    private static Map<String, Object> toMap(final HomeSummary summary, final Class<?> managedType, final AbstractEntity<?> summaryEntity) {
        final var isProperty = getPropertyAnnotation(IsProperty.class, managedType, summary.alias());
        final var map = new LinkedHashMap<String, Object>();
        map.put(KEY_ALIAS, summary.alias());
        map.put(KEY_COLUMN_TITLE, summary.maybeColumnTitle().orElse(null));
        map.put(KEY_TITLE, summary.title());
        map.put(KEY_DESC, summary.maybeDesc().orElse(null));
        map.put(KEY_VALUE, summaryEntity.get(summary.alias()));
        map.put(KEY_TYPE, stripIfNeeded(determinePropertyType(managedType, summary.alias())).getSimpleName());
        map.put(KEY_PRECISION, isProperty.precision() == IsProperty.DEFAULT_PRECISION ? null : isProperty.precision());
        map.put(KEY_SCALE, isProperty.scale() == IsProperty.DEFAULT_SCALE ? null : isProperty.scale());
        return map;
    }

    private Map<String, Object> noValues(final NoValuesReason reason) {
        return noValues(reason, successful(), Optional.empty());
    }

    /// @param result  an unsuccessful result provides the message
    ///
    private Map<String, Object> noValues(final NoValuesReason reason, final Result result, final Optional<String> maybeConfigTitle) {
        final var values = mkValues(maybeConfigTitle);
        values.put(KEY_NO_VALUES_REASON, reason.name());
        values.put(KEY_NO_VALUES_MESSAGE, result.isSuccessful() ? reason.defaultMessage : ofNullable(result.getMessage()).orElse(reason.defaultMessage));
        return values;
    }

    private LinkedHashMap<String, Object> mkValues(final Optional<String> maybeConfigTitle) {
        final var values = new LinkedHashMap<String, Object>();
        values.put(KEY_ITEM_TYPE, itemType);
        values.put(KEY_CONFIG_TITLE, maybeConfigTitle.orElse(null));
        return values;
    }

}
