package ua.com.fielden.platform.web.resources.webui;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.criteria.generator.ICriteriaGenerator;
import ua.com.fielden.platform.criteria.generator.impl.CriteriaReflector;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.data.generator.IGenerator;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.IAddToCriteriaTickManager;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.IAddToResultTickManager;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer;
import ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering;
import ua.com.fielden.platform.domaintree.impl.AbstractDomainTree;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.CritOnly;
import ua.com.fielden.platform.entity.annotation.CritOnly.Type;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.entity.meta.MetaPropertyFull;
import ua.com.fielden.platform.entity_centre.mnemonics.DateRangePrefixEnum;
import ua.com.fielden.platform.entity_centre.mnemonics.MnemonicEnum;
import ua.com.fielden.platform.entity_centre.review.criteria.DynamicColumnForExport;
import ua.com.fielden.platform.entity_centre.review.criteria.EnhancedCentreEntityQueryCriteria;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.pagination.IPage;
import ua.com.fielden.platform.reflection.AnnotationReflector;
import ua.com.fielden.platform.reflection.ClassesRetriever;
import ua.com.fielden.platform.reflection.Finder;
import ua.com.fielden.platform.reflection.PropertyTypeDeterminator;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.serialisation.jackson.DefaultValueContract;
import ua.com.fielden.platform.types.either.Either;
import ua.com.fielden.platform.types.either.Left;
import ua.com.fielden.platform.types.either.Right;
import ua.com.fielden.platform.types.tuples.T2;
import ua.com.fielden.platform.ui.config.EntityCentreConfig;
import ua.com.fielden.platform.ui.config.EntityCentreConfigCo;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.utils.EntityUtils;
import ua.com.fielden.platform.utils.Pair;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.centre.*;
import ua.com.fielden.platform.web.centre.api.EntityCentreConfig.ResultSetProp;
import ua.com.fielden.platform.web.centre.api.actions.EntityActionConfig;
import ua.com.fielden.platform.web.centre.api.context.CentreContextConfig;
import ua.com.fielden.platform.web.utils.EntityResourceUtils;

import java.lang.reflect.Field;
import java.util.*;
import java.util.Map.Entry;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.lang.Boolean.FALSE;
import static java.lang.Math.min;
import static java.util.Optional.*;
import static java.util.UUID.randomUUID;
import static ua.com.fielden.platform.criteria.generator.impl.SynchroniseCriteriaWithModelHandler.CRITERIA_ENTITY_ID;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTree.isBooleanCriterion;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTree.isDoubleCriterion;
import static ua.com.fielden.platform.entity_centre.review.criteria.EntityQueryCriteriaUtils.getAvailableProperties;
import static ua.com.fielden.platform.error.Result.failure;
import static ua.com.fielden.platform.error.Result.successful;
import static ua.com.fielden.platform.pagination.IPage.pageCount;
import static ua.com.fielden.platform.pagination.IPage.realPageCount;
import static ua.com.fielden.platform.serialisation.jackson.DefaultValueContract.*;
import static ua.com.fielden.platform.types.either.Either.left;
import static ua.com.fielden.platform.types.either.Either.right;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.EntityUtils.areEqual;
import static ua.com.fielden.platform.utils.EntityUtils.equalsEx;
import static ua.com.fielden.platform.web.centre.AbstractCentreConfigAction.APPLIED_CRITERIA_ENTITY_NAME;
import static ua.com.fielden.platform.web.centre.CentreConfigUtils.*;
import static ua.com.fielden.platform.web.centre.CentreContext.CHOSENENTITY_PROPERTY_NAME;
import static ua.com.fielden.platform.web.centre.CentreContext.INSTANCEBASEDCONTINUATION_PROPERTY_NAME;
import static ua.com.fielden.platform.web.centre.CentreUpdaterUtils.*;
import static ua.com.fielden.platform.web.centre.api.resultset.impl.FunctionalActionKind.FRONT;
import static ua.com.fielden.platform.web.resources.webui.CriteriaIndication.CHANGED;
import static ua.com.fielden.platform.web.resources.webui.CriteriaIndication.NONE;
import static ua.com.fielden.platform.web.resources.webui.CriteriaResource.*;
import static ua.com.fielden.platform.web.resources.webui.EntityResource.restoreActionConfig;
import static ua.com.fielden.platform.web.resources.webui.EntityResource.restoreMasterFunctionalEntity;
import static ua.com.fielden.platform.web.utils.EntityResourceUtils.*;

/// This utility class contains the methods that are shared across [CentreResource] and [CriteriaResource].
///
public class CentreResourceUtils<T extends AbstractEntity<?>> extends CentreUtils<T> {
    private static final Logger logger = LogManager.getLogger(CentreResourceUtils.class);
    public static final String CONFIG_DOES_NOT_EXIST = "Configuration does not exist.";
    private static final String SAVE_MSG = "Please save and try again.";
    public static final String SAVE_OWN_COPY_MSG = "Only sharing of your own configurations is supported. Please save as your copy and try again.";
    private static final String DUPLICATE_SAVE_MSG = "Please duplicate, save and try again.";

    /// The key for customObject's value containing save-as name.
    public static final String SAVE_AS_NAME = "saveAsName";

    /// The key for customObject's value containing save-as description.
    private static final String SAVE_AS_DESC = "saveAsDesc";

    /// The key for customObject's value containing configuration uuid.
    private static final String CONFIG_UUID = "configUuid";

    /// The key for customObject's value indicating whether centre configuration is dirty meaning it is changed or of [default, link, inherited] kind.
    static final String CENTRE_DIRTY = "centreDirty";

    /// The key for customObject's value containing meta values e.g. mnemonics.
    static final String META_VALUES = "metaValues";

    /// The key for customObject's value, which contains [CriteriaIndication].
    static final String CRITERIA_INDICATION = "criteriaIndication";

    /// The key for customObject's value containing the PREVIOUSLY_RUN diff string, which the client keeps for its last run.
    /// It is returned by run, navigate and refresh.
    /// See `CentreUpdater.createPreviouslyRunDiffString` for its format.
    static final String PREVIOUSLY_RUN_DIFF_STRING = "previouslyRunDiffString";

    /// The key of the PREVIOUSLY_RUN diff string that the client sends back.
    /// It is sent in the custom object of a centre context, and in the modifications holder of the selection criteria.
    /// It is absent if the centre has not been run in the client.
    static final String PREVIOUSLY_RUN_DIFF_STRING_KEY = "@@previouslyRunDiffString";

    /// The key of the kind of the action, whose centre context is sent in the custom object.
    /// Its values are the names of `FunctionalActionKind` constants.
    ///
    static final String ACTION_KIND_KEY = "@@actionKind";

    /// Logged when an action queries the criteria of the last run, but its context has no diff string of that run.
    /// The criteria of FRESH centre are queried instead.
    /// The actions that query these criteria are on the results view, which the client shows only after a run.
    /// So the diff string is missing in a client loaded before the diff string was introduced, until it is reloaded.
    /// The message names the user, as `%X{user}` of the standard log pattern is empty.
    ///
    static final String WARN_PREVIOUSLY_RUN_DIFF_STRING_MISSING =
        "The diff string of the last run should be present in the context of action [%s] of [%s] for user [%s], but it is not. "
        + "The criteria of FRESH centre are queried instead. "
        + "Reloading the application should resolve this.";

    /// Logged when the context of a front action has criteria that the centre no longer has.
    /// This happens if a criterion was removed or renamed after the context was stored, e.g., in a tiny hyperlink.
    /// Such criteria are ignored, and the other criteria of the context are applied.
    /// The message ends with the names of the ignored criteria, as the context names their values and meta-values.
    /// It is logged for every master that restores the context, so opening a tiny hyperlink may log it several times.
    ///
    static final String WARN_FRONT_ACTION_CRITERIA_IGNORED =
        "The context of a front action of [%s] for user [%s] has criteria that no longer exist. "
        + "They are ignored: %s";

    /// Logged with the exception when the value of a criterion in the context of a front action cannot be assigned to the criterion.
    /// This happens if the type of the criterion changed after the context was stored, e.g., in a tiny hyperlink.
    /// The criterion keeps its value of FRESH centre, and the other criteria of the context are applied.
    /// It is logged for every master that restores the context, so opening a tiny hyperlink may log it several times.
    ///
    static final String WARN_FRONT_ACTION_CRITERION_NOT_APPLIED =
        "The value of criterion [%s] in the context of a front action of [%s] for user [%s] could not be assigned. "
        + "The criterion keeps its value of FRESH centre.";

    /// The key for customObject's value containing the preferred view index.
    static final String PREFERRED_VIEW = "preferredView";

    /// The key for customObject's value containing the username.
    static final String USER_NAME = "userName";

    /// The key for customObject's value containing the config share validation error.
    static final String SHARE_ERROR = "shareError";

    /// Private default constructor to prevent instantiation.
    ///
    private CentreResourceUtils() {
    }

    private enum RunActions {
        RUN("run"),
        REFRESH("refresh"),
        NAVIGATE("navigate");

        private final String action;

        private RunActions(final String action) {
            this.action = action;
        }

        @Override
        public String toString() {
            return action;
        }
    }

    //--------------------------- CUSTOM OBJECTS [BEGIN] ---------------------------//

    /// Creates the 'custom object' that contains 'critMetaValues' and 'centreDirty'.
    ///
    static Map<String, Object> createCriteriaMetaValuesCustomObject(final Map<String, Map<String, Object>> criteriaMetaValues, final boolean centreDirty) {
        final Map<String, Object> customObject = new LinkedHashMap<>();
        customObject.put(CENTRE_DIRTY, centreDirty);
        customObject.put(META_VALUES, criteriaMetaValues);
        return customObject;
    }

    /// Creates a `custom object` containing `critMetaValues`, the `centreDirty` flag (see [#createCriteriaMetaValuesCustomObject(Map,boolean)]),
    /// and optional values for `saveAsName`, `saveAsDesc`, `configUuid`, `preferredView`, `shareError`.
    ///
    /// @param saveAsName        optional configuration title to update in the UI after returning to the client application
    /// @param configUuid        optional UUID of the configuration to update in the UI after returning to the client application
    /// @param autoRun           optional autoRun parameter of the configuration to update in the UI after returning to the client application
    /// @param saveAsDesc        optional tooltip for the configuration title to update in the UI after returning to the client application
    /// @param critIndicationOpt optional [CriteriaIndication] for the currently loaded centre configuration and result set; if present, promotes the 'Show selection criteria' button in EGI
    /// @param preferredView     optional preferred view index of the configuration to update in the UI after returning to the client application
    /// @param shareError        optional configuration sharing error message to update in the UI after returning to the client application
    ///
    static Map<String, Object> createCriteriaMetaValuesCustomObjectWithSaveAsInfo(
        final Map<String, Map<String, Object>> criteriaMetaValues,
        final boolean centreDirty,
        final Optional<Optional<String>> saveAsName,
        final Optional<Optional<String>> configUuid,
        final Optional<Boolean> autoRun,
        final Optional<Optional<String>> saveAsDesc,
        final Optional<CriteriaIndication> critIndicationOpt,
        final Optional<Integer> preferredView,
        final User user,
        final Optional<Optional<String>> shareError
    ) {
        final Map<String, Object> customObject = createCriteriaMetaValuesCustomObject(criteriaMetaValues, centreDirty);
        saveAsName.ifPresent(name -> {
            customObject.put(SAVE_AS_NAME, name.orElse(""));
        });
        configUuid.ifPresent(uuid -> {
            customObject.put(CONFIG_UUID, uuid.orElse(""));
        });
        autoRun.ifPresent(autoRunning -> {
            customObject.put(AUTO_RUN, autoRunning);
        });
        saveAsDesc.ifPresent(desc -> {
            customObject.put(SAVE_AS_DESC, desc.orElse(""));
        });
        critIndicationOpt.ifPresent(criteriaIndication -> {
            customObject.put(CRITERIA_INDICATION, criteriaIndication);
        });
        preferredView.ifPresent(prefView -> {
            customObject.put(PREFERRED_VIEW, prefView);
        });
        customObject.put(USER_NAME, user.getKey());
        shareError.ifPresent(message -> {
            customObject.put(SHARE_ERROR, message.orElse(null));
        });
        return customObject;
    }

    /// Creates the 'custom object' that contain `critMetaValues`, `centreDirty` flag (see [#createCriteriaMetaValuesCustomObject(Map,boolean)]) and `criteriaIndication`.
    ///
    /// @param criteriaIndication contains actual [CriteriaIndication] for currently loaded centre configuration and its result-set; this indication will be promoted to `Show selection criteria` button in EGI
    ///
    static Map<String, Object> createCriteriaMetaValuesCustomObject(final Map<String, Map<String, Object>> criteriaMetaValues, final boolean centreDirty, final CriteriaIndication criteriaIndication) {
        final Map<String, Object> customObject = createCriteriaMetaValuesCustomObject(criteriaMetaValues, centreDirty);
        customObject.put(CRITERIA_INDICATION, criteriaIndication);
        return customObject;
    }

    /// A predicate to determine whether `customObject` represents action `Run`.
    public static boolean isRunning(final Map<String, Object> customObject) {
        return RunActions.RUN.toString().equals(customObject.get("@@action"));
    }

    /// A predicate to determine whether `customObject` represents action with `retrieveAll` option.
    public static boolean isRetrieveAll(final Map<String, Object> customObject) {
        return Boolean.TRUE.equals(customObject.get("@@retrieveAll"));
    }

    /// A predicate to determine whether `customObject` represents action `Refresh`.
    public static boolean isRefreshing(final Map<String, Object> customObject) {
        return RunActions.REFRESH.toString().equals(customObject.get("@@action"));
    }

    /// Returns `true` if `autoRunning` action is performed, otherwise `false`.
    public static boolean isAutoRunning(final Map<String, Object> customObject) {
        return customObject.containsKey("@@autoRunning");
    }

    /// Creates the pair of `custom object` (that contain `resultEntities` and `pageCount`) and `resultEntities` (query run is performed
    /// inside).
    ///
    /// @param updatedPreviouslyRunCriteriaEntity  criteria entity created from PREVIOUSLY_RUN centre, not yet used for running.
    ///     For "running" action, PREVIOUSLY_RUN centre is created from FRESH centre.
    ///
    static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> Pair<Map<String, Object>, List<AbstractEntity<?>>> createCriteriaMetaValuesCustomObjectWithResult(
            final Map<String, Object> customObject,
            final M updatedPreviouslyRunCriteriaEntity) {
        final Map<String, Object> resultantCustomObject = new LinkedHashMap<>();
        final IAddToResultTickManager secondTick = updatedPreviouslyRunCriteriaEntity.getCentreDomainTreeMangerAndEnhancer().getSecondTick();
        IPage<T> page = null;
        final List<T> data;
        // At this stage all the necessary validations have succeeded and actual running is about to be performed.
        // The 'updatedPreviouslyRunCriteriaEntity' instance represents the criteria entity created from PREVIOUSLY_RUN centre.
        // For refresh / navigate action this centre is restored from the diff string that the client keeps for its last run.
        // For run action this centre was already updated from FRESH surrogate centre.
        // It includes "fresh" pageCapacity for the purposes of running.
        // FRESH pageCapacity may differ from PREVIOUSLY_RUN after DISCARD on selection criteria.
        // It may also differ after Customise Columns in another client.
        final String action = (String) customObject.get("@@action");
        final int pageNumber = isRunning(customObject) ? 0 : (Integer) customObject.get("@@pageNumber");
        final boolean retrieveAll = isRetrieveAll(customObject);
        if (isRunning(customObject)) {
            final Either<IPage<T>, Pair<List<T>, T>> resultData = run(retrieveAll, updatedPreviouslyRunCriteriaEntity);
            if (resultData.isLeft()) {
                page = resultData.asLeft().value();
                resultantCustomObject.put("summary", page.summary());
                data = page.data();
            } else {
                final Pair<List<T>, T> runData = resultData.asRight().value();
                data = runData.getKey();
                resultantCustomObject.put("summary", runData.getValue());
            }
        } else if (isRefreshing(customObject)) {
            final Either<Pair<IPage<T>, T>, Pair<List<T>, T>> resultData = refresh(retrieveAll, pageNumber, updatedPreviouslyRunCriteriaEntity);
            if (resultData.isLeft()) {
                final Pair<IPage<T>, T> refreshedData = resultData.asLeft().value();
                page = refreshedData.getKey();
                data = page.data();
                resultantCustomObject.put("summary", refreshedData.getValue());
            } else {
                final Pair<List<T>, T> refreshedData = resultData.asRight().value();
                data = refreshedData.getKey();
                resultantCustomObject.put("summary", refreshedData.getValue());
            }
        } else if (RunActions.NAVIGATE.toString().equals(action)) {
            final int pageCapacity = secondTick.getPageCapacity();
            try {
                page = updatedPreviouslyRunCriteriaEntity.getPage(pageNumber, pageCapacity);
            } catch (final Exception e) {
                logger.error(e);
                final Pair<IPage<T>, T> navigatedData = updatedPreviouslyRunCriteriaEntity.getPageWithSummaries(pageNumber, pageCapacity);
                page = navigatedData.getKey();
                resultantCustomObject.put("summary", navigatedData.getValue());
            }
            data = page.data();
        } else {
            data = new ArrayList<>();
        }
        resultantCustomObject.put("resultEntities", data);
        resultantCustomObject.put("columnWidths", createColumnWidths(secondTick, updatedPreviouslyRunCriteriaEntity.getEntityClass()));
        resultantCustomObject.put("resultConfig", createResultConfigObject(updatedPreviouslyRunCriteriaEntity));
        final int pageCount = page != null ? page.numberOfPages() : pageCount(realPageCount(data.size(), secondTick.getPageCapacity()));
        resultantCustomObject.put("pageCount", pageCount);
        resultantCustomObject.put("pageNumber", page != null ? page.no() : pageCount <= pageNumber ? pageCount - 1 : pageNumber);
        return new Pair<>(resultantCustomObject, (List<AbstractEntity<?>>) data);
    }

    /// Runs the entity centre with option `retrieveAll`. Returns [Right] with a list of entities of all matching entities and a summary, if `retrieveAll == true`.
    /// Otherwise, returns [Left] with [IPage], which should be the most common case.
    ///
    private static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> Either<IPage<T>, Pair<List<T>, T>> run(final boolean retrieveAll, final M criteria) {
        if (retrieveAll) {
            return right(criteria.getAllEntitiesWithSummary());
        } else {
            final int pageCapacity = criteria.getCentreDomainTreeMangerAndEnhancer().getSecondTick().getPageCapacity();
            return left(criteria.run(pageCapacity));
        }
    }

    /// Refreshes current page of entity centre based on `retrieveAll` option. Returns [Right] with list of entities and summary if true. Otherwise, returns [Left] with [IPage].
    ///
    private static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> Either<Pair<IPage<T>, T>, Pair<List<T>, T>> refresh(final boolean retrieveAll, final Integer pageNumber, final M criteria) {
        if (retrieveAll) {
            return right(criteria.getAllEntitiesWithSummary());
        } else {
            final int pageCapacity = criteria.getCentreDomainTreeMangerAndEnhancer().getSecondTick().getPageCapacity();
            return left(criteria.getPageWithSummaries(pageNumber, pageCapacity));
        }
    }

    /// Creates custom resultant object containing running configuration (e.g. pageCapacity, visibleRowsCount, visibleColumnsWithOrder etc.) to be sent to the client-side application.
    ///
    /// @param updatedPreviouslyRunCriteriaEntity  criteria entity created from PREVIOUSLY_RUN centre.
    ///     For "running" action, PREVIOUSLY_RUN centre is created from FRESH centre.
    ///
    private static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> Map<String, Object> createResultConfigObject(final M updatedPreviouslyRunCriteriaEntity) {
        final Map<String, Object> resultConfigObject = new LinkedHashMap<>();
        final Class<T> root = updatedPreviouslyRunCriteriaEntity.getEntityClass();
        final IAddToResultTickManager secondTick = updatedPreviouslyRunCriteriaEntity.getCentreDomainTreeMangerAndEnhancer().getSecondTick();
        resultConfigObject.put("availableColumns", getAvailableProperties(root, secondTick.checkedProperties(root)));
        resultConfigObject.put("visibleColumnsWithOrder", secondTick.usedProperties(root));
        resultConfigObject.put("orderingConfig", createOrderingProperties(secondTick.orderedProperties(root)));
        resultConfigObject.put("pageCapacity", secondTick.getPageCapacity());
        resultConfigObject.put("visibleRowsCount", secondTick.getVisibleRowsCount());
        resultConfigObject.put("numberOfHeaderLines", secondTick.getNumberOfHeaderLines());
        return resultConfigObject;
    }

    private static List<Map<String, String>> createOrderingProperties(final List<Pair<String, Ordering>> orderedProperties) {
        return orderedProperties.stream().map(pair -> {
            final Map<String, String> prop = new HashMap<>();
            prop.put("property", pair.getKey());
            prop.put("sorting", pair.getValue().name());
            return prop;
        }).collect(Collectors.toList());
    }

    /// This method is similar to [#createCriteriaMetaValuesCustomObjectWithResult(Map, EnhancedCentreEntityQueryCriteria)],
    ///  but instead of returning a list of entities, it returns a stream.
    ///
    static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> Stream<T> createCriteriaMetaValuesCustomObjectWithStream(
            final Map<String, Object> adhocParams,
            final M criteriaEntity,
            final List<List<DynamicColumnForExport>> dynamicProperties) {
        criteriaEntity.setDynamicProperties(dynamicProperties);
        final int fetchSize = min(ofNullable((Integer) adhocParams.get("fetchSize")).orElse(100), 100);
        final Long[] ids = adhocParams.get("ids") != null ? (Long[]) adhocParams.get("ids") : new Long[]{};
        return criteriaEntity.streamEntities(fetchSize, ids);
    }

    //---------------------------- CUSTOM OBJECTS [END] ----------------------------//

    /// Loads the surrogate centre identified by `surrogateName`, applies `centreConsumer` to it, and commits the result back.
    /// Used by all `centre*Adjuster` wirings in [#createCriteriaValidationPrototype] to share the load-mutate-commit triplet.
    /// Returns the mutated centre.
    /// Callers like `centreAdjuster` use it as the applied centre without a redundant reload.
    ///
    private static ICentreDomainTreeManagerAndEnhancer loadMutateAndCommitCentre(
        final String surrogateName,
        final Consumer<ICentreDomainTreeManagerAndEnhancer> centreConsumer,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        final var centre = updateCentre(user, miType, surrogateName, saveAsName, webUiConfig, companionFinder);
        centreConsumer.accept(centre);
        commitCentreWithoutConflicts(user, miType, surrogateName, saveAsName, centre, null /* newDesc */, webUiConfig, companionFinder);
        return centre;
    }

    /// Restores the PREVIOUSLY_RUN centre from the diff string of `criteriaEntity`, and applies `centreConsumer` to it.
    /// The diff string of `criteriaEntity` is then replaced with the diff string of the mutated centre.
    /// The client receives the new diff string in the response and keeps it.
    ///
    /// Returns the mutated centre.
    /// Returns an empty [Optional] if the centre has not been run in the client, which then has no diff string.
    ///
    private static Optional<ICentreDomainTreeManagerAndEnhancer> mutatePreviouslyRunDiffString(
        final EnhancedCentreEntityQueryCriteria<?, ?> criteriaEntity,
        final Consumer<ICentreDomainTreeManagerAndEnhancer> centreConsumer,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        return ofNullable(criteriaEntity.previouslyRunDiffString()).map(previouslyRunDiffString -> {
            final var previouslyRunCentre = restorePreviouslyRunCentre(previouslyRunDiffString, miType, webUiConfig, companionFinder);
            centreConsumer.accept(previouslyRunCentre);
            criteriaEntity.setPreviouslyRunDiffString(createPreviouslyRunDiffString(previouslyRunCentre, miType, webUiConfig));
            return previouslyRunCentre;
        });
    }

    private static Map<String, Map<String, Integer>> createColumnWidths(final IAddToResultTickManager secondTick, final Class<?> root) {
        // Only static (checked) properties are emitted.
        // Dynamic-column overrides are baked into each `dynamicColumns.*Columns` entry.
        // See `CriteriaResource.createDynamicProperties` for that.
        // They reach the client via the per-column `[[item.width]]` / `[[item.growFactor]]` bindings.
        // So they don't need a second pass through this payload.
        return secondTick.checkedProperties(root)
               .stream()
               .map(property -> Pair.pair(
                       property,
                       Map.of(
                       "newWidth", secondTick.getWidth(root, property),
                       "newGrowFactor", secondTick.getGrowFactor(root, property)
               )))
               .collect(Collectors.toMap(Pair::getKey, Pair::getValue));
    }

    /// Creates the holder of meta-values (missingValue, not, exclusive etc.) for criteria of concrete `miType`.
    ///
    /// The holder should contain only those meta-values, which are different from default values, that are defined in [DefaultValueContract].
    /// Client-side logic should also be smart-enough to understand which values are currently relevant, even if they do not exist in transferred object.
    ///
    static Map<String, Map<String, Object>> createCriteriaMetaValues(final ICentreDomainTreeManagerAndEnhancer cdtmae, final Class<AbstractEntity<?>> root) {
        final Map<String, Map<String, Object>> metaValues = new LinkedHashMap<>();
        for (final String checkedProp : cdtmae.getFirstTick().checkedProperties(root)) {
            if (!AbstractDomainTree.isPlaceholder(checkedProp)) {
                metaValues.put(checkedProp, createMetaValuesFor(root, checkedProp, cdtmae));
            }
        }
        return metaValues;
    }

    /// Creates the map of meta-values for the specified property based on `cdtmae` configuration.
    ///
    private static Map<String, Object> createMetaValuesFor(final Class<AbstractEntity<?>> root, final String prop, final ICentreDomainTreeManagerAndEnhancer cdtmae) {
        final IAddToCriteriaTickManager tickManager = cdtmae.getFirstTick();

        final Map<String, Object> metaValues = new LinkedHashMap<>();

        if (isDoubleCriterion(managedType(root, cdtmae), prop) && !isBooleanCriterion(managedType(root, cdtmae), prop)) {
            final Boolean exclusive = tickManager.getExclusive(root, prop);
            if (!isExclusiveDefault(exclusive)) {
                metaValues.put("exclusive", exclusive);
            }
            final Boolean exclusive2 = tickManager.getExclusive2(root, prop);
            if (!isExclusive2Default(exclusive2)) {
                metaValues.put("exclusive2", exclusive2);
            }
        }
        final Class<?> propertyType = StringUtils.isEmpty(prop) ? managedType(root, cdtmae) : PropertyTypeDeterminator.determinePropertyType(managedType(root, cdtmae), prop);
        if (EntityUtils.isDate(propertyType)) {
            final DateRangePrefixEnum datePrefix = tickManager.getDatePrefix(root, prop);
            if (!isDatePrefixDefault(datePrefix)) {
                metaValues.put("datePrefix", datePrefix);
            }
            final MnemonicEnum dateMnemonic = tickManager.getDateMnemonic(root, prop);
            if (!isDateMnemonicDefault(dateMnemonic)) {
                metaValues.put("dateMnemonic", dateMnemonic);
            }
            final Boolean andBefore = tickManager.getAndBefore(root, prop);
            if (!isAndBeforeDefault(andBefore)) {
                metaValues.put("andBefore", andBefore);
            }
        }
        final Boolean orNull = tickManager.getOrNull(root, prop);
        if (!isOrNullDefault(orNull)) {
            metaValues.put("orNull", orNull);
        }
        final Boolean not = tickManager.getNot(root, prop);
        if (!isNotDefault(not)) {
            metaValues.put("not", not);
        }
        final Integer orGroup = tickManager.getOrGroup(root, prop);
        if (!isOrGroupDefault(orGroup)) {
            metaValues.put("orGroup", orGroup);
        }

        return metaValues;
    }

    /// Applies all meta values, that are located in `modifiedPropertiesHolder``, to `cdtmae` (taken from `miType` and `gdtm`).
    ///
    private static void applyMetaValues(final ICentreDomainTreeManagerAndEnhancer cdtmae, final Class<AbstractEntity<?>> root, final Map<String, Object> modifiedPropertiesHolder) {
        final Map<String, Map<String, Object>> metaValues = (Map<String, Map<String, Object>>) modifiedPropertiesHolder.get("@@metaValues");

        for (final Entry<String, Map<String, Object>> propAndMetaValues : metaValues.entrySet()) {
            final String prop = propAndMetaValues.getKey();

            final Map<String, Object> mValues = propAndMetaValues.getValue();
            if (isDoubleCriterion(managedType(root, cdtmae), prop) && !isBooleanCriterion(managedType(root, cdtmae), prop)) {
                cdtmae.getFirstTick().setExclusive(root, prop, mValues.get("exclusive") != null ? (Boolean) mValues.get("exclusive") : null);
                cdtmae.getFirstTick().setExclusive2(root, prop, mValues.get("exclusive2") != null ? (Boolean) mValues.get("exclusive2") : null);
            }
            final Class<?> propertyType = StringUtils.isEmpty(prop) ? managedType(root, cdtmae) : PropertyTypeDeterminator.determinePropertyType(managedType(root, cdtmae), prop);
            if (EntityUtils.isDate(propertyType)) {
                cdtmae.getFirstTick().setDatePrefix(root, prop, mValues.get("datePrefix") != null ? DateRangePrefixEnum.valueOf(mValues.get("datePrefix").toString()) : null);
                cdtmae.getFirstTick().setDateMnemonic(root, prop, mValues.get("dateMnemonic") != null ? MnemonicEnum.valueOf(mValues.get("dateMnemonic").toString()) : null);
                cdtmae.getFirstTick().setAndBefore(root, prop, mValues.get("andBefore") != null ? (Boolean) mValues.get("andBefore") : null);
            }

            cdtmae.getFirstTick().setOrNull(root, prop, mValues.get("orNull") != null ? (Boolean) mValues.get("orNull") : null);
            cdtmae.getFirstTick().setNot(root, prop, mValues.get("not") != null ? (Boolean) mValues.get("not") : null);
            cdtmae.getFirstTick().setOrGroup(root, prop, mValues.get("orGroup") != null ? (Integer) mValues.get("orGroup") : null);
        }
    }

    /// Creates the validation prototype for criteria entity of concrete `miType`.
    ///
    /// The entity creation process uses rigorous generation of criteria type and the instance every time (based on cdtmae of concrete miType).
    ///
    static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> M createCriteriaValidationPrototype(
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Optional<String> saveAsName,
            final ICentreDomainTreeManagerAndEnhancer cdtmae,
            final ICompanionObjectFinder companionFinder,
            final ICriteriaGenerator critGenerator,
            final Long previousVersion,
            final User user,
            final IWebUiConfig webUiConfig,
            final ICentreConfigSharingModel sharingModel) {
        // generates validation prototype
        final M validationPrototype = (M) critGenerator.<T>generateCentreQueryCriteria(cdtmae);

        validationPrototype.setMiType(miType);

        // Functions for companion implementations:

        // returns an updated version of centre
        validationPrototype.setFreshCentreSupplier(() -> updateCentre(user, miType, FRESH_CENTRE_NAME, saveAsName, webUiConfig, companionFinder));
        validationPrototype.setSavedCentreSupplier(() -> updateCentre(user, miType, SAVED_CENTRE_NAME, saveAsName, webUiConfig, companionFinder));
        // Returns PREVIOUSLY_RUN centre restored from the diff string that the client keeps.
        // It is used by actions on the results view, which the client shows only after a run.
        // Fails with `ERR_PREVIOUSLY_RUN_NOT_AVAILABLE` if the client has not sent the diff string.
        validationPrototype.setPreviouslyRunCentreSupplier(() ->
            restorePreviouslyRunCentre(validationPrototype.previouslyRunDiffString(), miType, webUiConfig, companionFinder)
        );

        // returns whether centre (defined by 'specificSaveAsName, freshCentreSupplier' arguments) is changed from previously saved (or the very original) configuration version or it is New (aka default, link or inherited)
        validationPrototype.setCentreDirtyCalculatorWithSavedSupplier(savedCentreSupplier -> specificSaveAsName -> freshCentreSupplier ->
            isDefaultOrLink(specificSaveAsName) // this is very cheap operation
            || isFreshCentreChanged( // this operation has been chosen to be calculated before isInherited as it is assumed to be slightly cheaper than isInherited
                freshCentreSupplier.get(),
                savedCentreSupplier.get()
            )
            || isInherited(specificSaveAsName, validationPrototype)
        );
        validationPrototype.setCentreDirtyCalculator(specificSaveAsName -> freshCentreSupplier ->
            validationPrototype.centreDirtyCalculatorWithSavedSupplier()
                .apply(() -> updateCentre(user, miType, SAVED_CENTRE_NAME, specificSaveAsName, webUiConfig, companionFinder))
                .apply(specificSaveAsName)
                .apply(freshCentreSupplier)
        );

        // returns whether centre is changed from previously saved (or the very original) configuration version or it is New (aka default, link or inherited)
        validationPrototype.setCentreDirtyGetter(
            () -> validationPrototype.centreDirtyCalculator().apply(saveAsName).apply(
                () -> updateCentre(user, miType, FRESH_CENTRE_NAME, saveAsName, webUiConfig, companionFinder)
            )
        );
        // creates criteria validation prototype for concrete saveAsName
        validationPrototype.setCriteriaValidationPrototypeCreator(validationPrototypeSaveAsName ->
            createCriteriaValidationPrototype(
                miType,
                validationPrototypeSaveAsName,
                updateCentre(user, miType, FRESH_CENTRE_NAME, validationPrototypeSaveAsName, webUiConfig, companionFinder),
                companionFinder, critGenerator, -1L,
                user,
                webUiConfig, sharingModel
            )
        );
        // creates custom object representing centre information for concrete criteriaEntity and saveAsName
        validationPrototype.setCentreCustomObjectGetter(appliedCriteriaEntity -> customObjectSaveAsName -> configUuid -> preferredView -> shareError -> {
            final ICentreDomainTreeManagerAndEnhancer freshCentre = appliedCriteriaEntity.getCentreDomainTreeMangerAndEnhancer();
            // In both cases (criteria entity valid or not) create customObject with criteriaEntity to be returned and bound into tg-entity-centre after save.
            final Map<String, Object> customObject = createCriteriaMetaValuesCustomObjectWithSaveAsInfo(
                createCriteriaMetaValues(freshCentre, getEntityType(miType)),
                validationPrototype.centreDirtyCalculator().apply(customObjectSaveAsName).apply(() -> freshCentre),
                of(customObjectSaveAsName),
                configUuid,
                of(false), // even though configuration can be runAutomatically, do not perform auto-running on any action (except Load, see CentreConfigLoadActionDao)
                of(validationPrototype.centreTitleAndDesc(customObjectSaveAsName).map(titleDesc -> titleDesc._2)),
                empty(), // do not calculate criteria indication on any action (except SAVE for save-as config, see CentreConfigSaveActionProducer)
                preferredView,
                user,
                shareError
            );
            customObject.put(APPLIED_CRITERIA_ENTITY_NAME, appliedCriteriaEntity);
            return customObject;
        });
        // Performs mutation function centreConsumer against FRESH centre and saves it into persistent storage.
        // Also performs it against PREVIOUSLY_RUN diff string, if the client keeps one.
        // The diff string is then replaced with the result.
        // Returns applied FRESH centre.
        //
        // Without a diff string, only FRESH centre is mutated.
        // This is always so for *active only* in criteria autocompleters (`CriteriaEntityAutocompletionResource`).
        // Their criteria entity has no diff string, and their response does not return one.
        // *Active only* affects neither the query nor the results, so the last run in the client stays valid.
        // It is also the case for the preferred view, corrected on loading if it no longer exists in Centre DSL.
        // This can happen before a run.
        validationPrototype.setCentreAdjuster(centreConsumer -> {
            final var centre = loadMutateAndCommitCentre(FRESH_CENTRE_NAME, centreConsumer, user, miType, saveAsName, webUiConfig, companionFinder);
            mutatePreviouslyRunDiffString(validationPrototype, centreConsumer, miType, webUiConfig, companionFinder);
            return centre;
        });
        // Performs mutation function centreConsumer (column widths adjustments) against PREVIOUSLY_RUN diff string.
        // Then copies column widths / grow factors to FRESH centre, which is saved into persistent storage.
        // Columns are resized on the results view, which the client shows only after a run.
        // Fails with `ERR_PREVIOUSLY_RUN_NOT_AVAILABLE` if the client has not sent the diff string.
        validationPrototype.setCentreColumnWidthsAdjuster(centreConsumer -> {
            final var previouslyRunCentre = mutatePreviouslyRunDiffString(
                validationPrototype,
                centreConsumer,
                miType,
                webUiConfig,
                companionFinder
            ).orElseThrow(() -> failure(ERR_PREVIOUSLY_RUN_NOT_AVAILABLE));
            // The diffs are not applicable to 'fresh' centre.
            // This is due to ability of 'fresh' centre to differ from 'previouslyRun' centre.
            // Such mismatch appears after pressing Discard on selection criteria, or after changing columns elsewhere.
            // That's why we need to carefully override only widths and grow factors of 'fresh' centre.
            // They are taken from 'previouslyRun' centre.
            // All other unrelated to CentreColumnWidthConfigUpdater information should remain 'as is'.
            final var freshCentre = updateCentre(
                user,
                miType,
                FRESH_CENTRE_NAME,
                saveAsName,
                webUiConfig,
                companionFinder
            );
            freshCentre.getSecondTick().setWidthsAndGrowFactors(previouslyRunCentre.getSecondTick().getWidthsAndGrowFactors());
            freshCentre.getSecondTick().setDynamicWidthsAndGrowFactors(
                previouslyRunCentre.getSecondTick().getDynamicWidthsAndGrowFactors()
            );
            freshCentre.getSecondTick().setDynamicLastSeenMap(previouslyRunCentre.getSecondTick().getDynamicLastSeenMap());
            commitCentreWithoutConflicts(
                user,
                miType,
                FRESH_CENTRE_NAME,
                saveAsName,
                freshCentre,
                null /* newDesc */,
                webUiConfig,
                companionFinder
            );
        });
        // SAVED-half of the silent adjuster — the FRESH and PREVIOUSLY_RUN halves are covered by `centreAdjuster`.
        // `EnhancedCentreEntityQueryCriteria.adjustCentreSilently` composes the two.
        // So FRESH, SAVED and the PREVIOUSLY_RUN diff string are kept in sync.
        // The combined effect is invisible to dirty-state tracking — indicator stays grey and SAVE stays disabled.
        // Intended for housekeeping mutations such as the dynamic-column eviction sweep / lastSeen bumping.
        // See `CriteriaResource.refreshAndEvictDynamicEntries` for the canonical caller.
        validationPrototype.setCentreSilentAdjuster(centreConsumer ->
            loadMutateAndCommitCentre(SAVED_CENTRE_NAME, centreConsumer, user, miType, saveAsName, webUiConfig, companionFinder)
        );
        // performs deletion of current owned configuration
        validationPrototype.setCentreDeleter(() ->
            // removes the associated surrogate centres
            removeCentres(user, miType, saveAsName, companionFinder, FRESH_CENTRE_NAME, SAVED_CENTRE_NAME)
        );
        // overrides SAVED centre configuration by FRESH one -- 'saves' centre
        validationPrototype.setFreshCentreSaver(() -> {
            final var freshCentre = updateCentre(
                user,
                miType,
                FRESH_CENTRE_NAME,
                saveAsName,
                webUiConfig,
                companionFinder
            );
            commitCentreWithoutConflicts(user, miType, SAVED_CENTRE_NAME, saveAsName, freshCentre, null, webUiConfig, companionFinder);
            return (customObject, criteriaIndicationName) -> {
                if (CHANGED.name().equals(criteriaIndicationName)) {
                    customObject.put(CRITERIA_INDICATION, NONE);
                }
                return customObject;
            };
        });
        // overrides FRESH default centre configuration by FRESH current centre configuration; makes default config as preferred -- 'duplicates' centre
        validationPrototype.setConfigDuplicateAction(() -> {
            final var freshCentre = updateCentre(
                user,
                miType,
                FRESH_CENTRE_NAME,
                saveAsName,
                webUiConfig,
                companionFinder
            );
            commitCentreWithoutConflicts(user, miType, FRESH_CENTRE_NAME, empty(), freshCentre, null, webUiConfig, companionFinder);
            findConfigOpt(
                miType,
                user,
                NAME_OF.apply(FRESH_CENTRE_NAME).apply(empty()),
                companionFinder,
                FETCH_CONFIG_AND_INSTRUMENT.with("runAutomatically")
            ).ifPresent(config -> {
                final EntityCentreConfigCo co$EntityCentreConfig = companionFinder.find(EntityCentreConfig.class);
                co$EntityCentreConfig.saveWithRetry(config.setRunAutomatically(validationPrototype.centreRunAutomatically(saveAsName))); // copy runAutomatically from current configuration (saveAsName) into default configuration (empty())
            });
            // when switching to default configuration we need to make it preferred
            validationPrototype.makePreferredConfig(empty()); // 'default' kind -- can be preferred; only 'link / inherited from shared' can not be preferred
        });
        // updates inherited centre with title 'saveAsNameToLoad' from upstream base user's configuration -- just before LOAD action
        // Unsaved changes are kept, in which case only SAVED is renewed.
        validationPrototype.setInheritedFromBaseCentreUpdater(saveAsNameToLoad ->
            renewInheritedFromBase(user, miType, of(saveAsNameToLoad), true, webUiConfig, companionFinder)
        );
        // updates inherited centre with title 'saveAsNameToLoad' from upstream shared configuration -- just before LOAD action
        validationPrototype.setInheritedFromSharedCentreUpdater(saveAsNameToLoad -> configUuid -> {
            return updateInheritedFromShared(configUuid, miType, of(saveAsNameToLoad), user, companionFinder, of(() -> isFreshCentreChanged(
                updateCentre(user, miType, FRESH_CENTRE_NAME, of(saveAsNameToLoad), webUiConfig, companionFinder),
                updateCentre(user, miType, SAVED_CENTRE_NAME, of(saveAsNameToLoad), webUiConfig, companionFinder)
            )))
            .map(upstreamConfig -> of(obtainTitleFrom(upstreamConfig.getTitle(), SAVED_CENTRE_NAME)))
            .orElseGet(() -> of(saveAsNameToLoad));
        });
        // clears default centre and fully prepares it for usage
        validationPrototype.setDefaultCentreClearer(() -> {
            removeCentres(user, miType, empty(), companionFinder, FRESH_CENTRE_NAME, SAVED_CENTRE_NAME);
            updateCentre(user, miType, FRESH_CENTRE_NAME, empty(), webUiConfig, companionFinder);
            // Do not leave only FRESH centre out of two (FRESH + SAVED) => update SAVED centre explicitly.
            updateCentre(user, miType, SAVED_CENTRE_NAME, empty(), webUiConfig, companionFinder);
        });
        // applies new criteria from client application against FRESH centre and returns respective criteria entity
        validationPrototype.setFreshCentreApplier(modifHolder -> {
            return createCriteriaEntityWithoutConflicts(
                modifHolder,
                companionFinder,
                critGenerator,
                miType,
                saveAsName,
                user,
                webUiConfig,
                sharingModel
            );
        });
        // returns title / desc for named (inherited or owned) configuration and empty optional for unnamed (default) configuration
        validationPrototype.setCentreTitleAndDescGetter(saveAsNameForTitleAndDesc -> {
            return saveAsNameForTitleAndDesc.map(name -> t2(name, updateCentreDesc(user, miType, of(name), companionFinder)));
        });
        // returns runAutomatically from Centre DSL config
        validationPrototype.setDefaultRunAutomaticallySupplier(() -> defaultRunAutomatically(miType, webUiConfig));
        // returns runAutomatically for named (inherited or owned, also link) configuration and unnamed (default) configuration
        validationPrototype.setCentreRunAutomaticallyGetter(saveAsNameForRunAutomatically -> {
            return updateCentreRunAutomatically(user, miType, saveAsNameForRunAutomatically, companionFinder, webUiConfig, validationPrototype);
        });
        // returns dashboardable indicator for named (inherited or owned) configuration and false for unnamed (default) configuration
        validationPrototype.setCentreDashboardableGetter(saveAsNameForDashboardable -> {
            return saveAsNameForDashboardable.map(name -> updateCentreDashboardable(user, miType, of(name), companionFinder)).orElse(false);
        });
        // returns dashboard refresh frequency for named (inherited or owned) configuration and null for unnamed (default) configuration
        validationPrototype.setCentreDashboardRefreshFrequencyGetter(saveAsNameForDashboardable -> {
            return saveAsNameForDashboardable.map(
                name -> updateCentreDashboardRefreshFrequency(user, miType, of(name), companionFinder)
            ).orElse(null);
        });
        // returns configUuid for named (inherited, owned or link) configuration and empty optional for unnamed (default) configuration
        validationPrototype.setCentreConfigUuidGetter(saveAsNameForConfigUuid -> {
            return updateCentreConfigUuid(user, miType, saveAsNameForConfigUuid, companionFinder);
        });
        // changes title / desc for current saveAsName'd configuration; returns custom object containing centre information
        validationPrototype.setCentreEditor(newName -> newDesc -> dashboardable -> dashboardRefreshFrequency -> {
            editCentreTitleAndDesc(user, miType, saveAsName, newName, newDesc, dashboardable, dashboardRefreshFrequency, companionFinder);
            // currently loaded configuration should remain preferred -- no action is required
            return validationPrototype.centreCustomObject(
                createCriteriaEntityWithoutConflicts(
                    validationPrototype.centreContextHolder().getModifHolder(),
                    companionFinder,
                    critGenerator,
                    miType,
                    of(newName),
                    user,
                    webUiConfig,
                    sharingModel
                ),
                of(newName),
                empty(), // no need to update already existing client-side configUuid
                empty(), // no need to update already loaded preferredView
                empty() // no need to update already loaded shareError
            );
        });
        // changes runAutomatically for current saveAsName'd configuration; returns custom object containing centre information
        validationPrototype.setCentreConfigurator(runAutomatically -> {
            configureCentre(user, miType, saveAsName, runAutomatically, companionFinder);
            // currently loaded configuration should remain preferred -- no action is required
            return validationPrototype.centreCustomObject(
                createCriteriaEntityWithoutConflicts(
                    validationPrototype.centreContextHolder().getModifHolder(),
                    companionFinder,
                    critGenerator,
                    miType,
                    saveAsName,
                    user,
                    webUiConfig,
                    sharingModel
                ),
                saveAsName,
                empty(), // no need to update already existing client-side configUuid
                empty(), // no need to update already loaded preferredView
                empty() // no need to update already loaded shareError
            );
        });
        // performs copying of current configuration with the specified title / desc; makes it preferred; returns custom object containing centre information
        validationPrototype.setCentreSaver(newName -> newDesc -> dashboardable -> dashboardRefreshFrequency -> {
            final Optional<String> newSaveAsName = of(newName);
            final var freshCentre = updateCentre(
                user,
                miType,
                FRESH_CENTRE_NAME,
                saveAsName,
                webUiConfig,
                companionFinder
            );
            // save 'freshCentre' with a new name into FRESH / SAVED -- button SAVE will be disabled
            final String newConfigUuid = randomUUID().toString();
            final Function<String, Consumer<String>> createAndOverrideUuid = newDescription -> surrogateName -> {
                commitCentreWithoutConflicts(user, miType, surrogateName, newSaveAsName, freshCentre, newDescription, webUiConfig, companionFinder);
                findConfigOpt(
                    miType,
                    user,
                    NAME_OF.apply(surrogateName).apply(newSaveAsName),
                    companionFinder,
                    FETCH_CONFIG_AND_INSTRUMENT.with("configUuid").with("dashboardable").with("dashboardableDate").with(
                        "dashboardRefreshFrequency"
                    ).with("runAutomatically")
                )
                    .ifPresent(config -> {
                        if (FRESH_CENTRE_NAME.equals(surrogateName)) {
                            config.setDashboardable(dashboardable);
                            config.setDashboardRefreshFrequency(dashboardRefreshFrequency);
                            config.setRunAutomatically(validationPrototype.centreRunAutomatically(saveAsName)); // copy runAutomatically from currently loaded centre configuration being copied
                        }
                        final EntityCentreConfigCo co$EntityCentreConfig = companionFinder.find(EntityCentreConfig.class);
                        co$EntityCentreConfig.saveWithRetry(config.setConfigUuid(newConfigUuid));
                    }); // update with newConfigUuid
            };
            createAndOverrideUuid.apply(newDesc).accept(FRESH_CENTRE_NAME);
            createAndOverrideUuid.apply(null).accept(SAVED_CENTRE_NAME);

            // when switching to new configuration we need to make it preferred
            // it is of 'own save-as' kind -- can be preferred; only 'link / inherited from shared' can not be preferred
            makePreferred(user, miType, newSaveAsName, companionFinder, webUiConfig);

            final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> appliedCriteriaEntity =
                createCriteriaEntityWithoutConflicts(
                    validationPrototype.centreContextHolder().getModifHolder(),
                    companionFinder,
                    critGenerator,
                    miType,
                    newSaveAsName,
                    user,
                    webUiConfig,
                    sharingModel
                );

            return validationPrototype.centreCustomObject(
                appliedCriteriaEntity,
                newSaveAsName,
                of(of(newConfigUuid)),
                empty(), // do not update preferredView on client when copying centre configuration
                of(appliedCriteriaEntity.shareError()) // update shareError after config transitioning
            );
        });
        // returns ordered alphabetically list of 'loadable' configurations for current user
        validationPrototype.setLoadableCentresSupplier(
            saveAsNameOpt -> () -> loadableConfigurations(user, miType, companionFinder, sharingModel).apply(saveAsNameOpt)
        );
        // returns currently loaded configuration's saveAsName
        validationPrototype.setSaveAsNameSupplier(() -> saveAsName);
        // makes 'saveAsNameToBecomePreferred' configuration preferred in case where it differs from currently loaded configuration; does nothing otherwise
        validationPrototype.setPreferredConfigMaker(saveAsNameToBecomePreferred -> {
            if (!equalsEx(saveAsNameToBecomePreferred, saveAsName)) {
                // please note currently loaded configuration can be preferred (default, own save-as, base) or not (link, shared);
                // for embedded centres only default configuration can be preferred, but still named configurations may exist
                makePreferred(user, miType, saveAsNameToBecomePreferred, companionFinder, webUiConfig);
            }
        });
        /*
         * Validates share action context, i.e. returns failure {@link Result} in case where configuration can not be shared and successful {@link Result} otherwise.
         *
         * The rules are the following:
         * 1. default config -- `Please save and try again.`
         * 2. non-existent config -- `Configuration does not exist.`
         * 3. loaded link config -- `Please save and try again.`
         * 4. inherited from shared / base config -- `Only sharing of your own configurations is supported. Please save as your copy and try again.`
         * 5. inherited from shared / base, deleted upstream, config -- `Please duplicate, save and try again.`
         * 6. inherited from shared, made unshared -- `Please duplicate, save and try again.`
         */
        final Supplier<Result> shareValidator = () -> {
            if (saveAsName.isEmpty()) {
                return failure(SAVE_MSG); // default configuration (the one with empty saveAsName) can not be shared
            }
            final Optional<String> configUuidOpt = validationPrototype.centreConfigUuid(saveAsName);
            if (configUuidOpt.isEmpty()) {
                return failure(CONFIG_DOES_NOT_EXIST); // all non-default configurations should have uuid; handle gracefully just in case
            }
            final String configUuid = configUuidOpt.get();
            final var freshConfigOpt = findConfigOptByUuid(configUuid, user, miType, FRESH_CENTRE_NAME, companionFinder);
            if (freshConfigOpt.isEmpty()) {
                return failure(CONFIG_DOES_NOT_EXIST); // configuration does not exist and can not be shared
            }
            if (isDefaultOrLinkOrInherited(saveAsName, validationPrototype)) {
                if (isDefaultOrLink(saveAsName)) {
                    return failure(SAVE_MSG); // [link] configuration can not be shared
                }
                return failure(SAVE_OWN_COPY_MSG); // [inherited from shared; inherited from base] configuration can not be shared
            }
            final var savedConfigOpt = findConfigOptByUuid(configUuid, miType, SAVED_CENTRE_NAME, companionFinder);
            if (savedConfigOpt.isEmpty() // in case where there is no configuration creator then it was inherited from base / shared and original configuration was deleted; this type of configuration (inherited, no upstream) still can exist and act like own-save as, however it should not be used for sharing
             || !areEqual(savedConfigOpt.get().getOwner(), user)) { // the creator of configuration is not current user; it means that configuration was made not shared to this user by original creator, and it should not be used for sharing
                return failure(DUPLICATE_SAVE_MSG);
            }
            return successful("Ok");
        };
        /*
         * Validates share action context, i.e. returns non-empty of(String) error message in case where configuration can not be shared and empty Optional otherwise.
         *
         * The rules are the following:
         * 1. default config -- `Please save and try again.`
         * 2. non-existent config -- `Configuration does not exist.`
         * 3. loaded link config -- `Please save and try again.`
         * 4. inherited from shared / base config -- `Only sharing of your own configurations is supported. Please save as your copy and try again.`
         * 5. inherited from shared / base, deleted upstream, config -- `Please duplicate, save and try again.`
         * 6. inherited from shared, made unshared -- `Please duplicate, save and try again.`
         */
        validationPrototype.setShareErrorSupplier(() -> {
            final Result shareValidationResult = shareValidator.get();
            return shareValidationResult.isSuccessful() ? empty() : of(shareValidationResult.getMessage());
        });

        final Field idField = Finder.getFieldByName(validationPrototype.getType(), AbstractEntity.ID);
        final boolean idAccessible = idField.isAccessible();
        idField.setAccessible(true);
        try {
            idField.set(validationPrototype, CRITERIA_ENTITY_ID); // here the fictional id is populated to mark the entity as persisted!
            idField.setAccessible(idAccessible);
        } catch (IllegalArgumentException | IllegalAccessException e) {
            idField.setAccessible(idAccessible);
            logger.error(e.getMessage(), e);
            throw new IllegalStateException(e);
        }

        final Field versionField = Finder.getFieldByName(validationPrototype.getType(), AbstractEntity.VERSION);
        final boolean accessible = versionField.isAccessible();
        versionField.setAccessible(true);
        try {
            // Here the version of validation prototype is set to be increased comparing to previousVersion.
            // This action is necessary to indicate that the criteria entity was changed (by other fictional user) since new modifications arrive.
            // But to be clear -- the criteria entity is 'changed' because it is originated from ICDTMAE, which has been changed during previous validation cycle.
            versionField.set(validationPrototype, previousVersion + 1);
            versionField.setAccessible(accessible);
        } catch (IllegalArgumentException | IllegalAccessException e) {
            versionField.setAccessible(accessible);
            logger.error(e.getMessage(), e);
            throw new IllegalStateException(e);
        }

        // IMPORTANT: after the creation of criteria validation prototype there can exist an 'required' validation errors.
        //     But, why? It seems, that just newly created entity should be empty.. But this is not the case --
        //     the entity has been already applied the values from 'cdtmae' during CriteriaGenerator generation process.
        //     So, we potentially have the 'required' errors -- need to disregard all of them!
        //     (for e.g., in TridentFleet it fixes the errors if no DdsStationAssigner is specified)
        return EntityResourceUtils.disregardUntouchedRequiredProperties(
                resetMetaStateForCriteriaValidationPrototype(
                        validationPrototype,
                        EntityResourceUtils.getOriginalManagedType(validationPrototype.getType(), cdtmae)//
                ), new LinkedHashSet<>(), true /* isCriteriaEntity */
        );
    }

    /// Resets the meta state for the specified criteria entity.
    ///
    /// The meta state reset is necessary to make the criteria entity like `just saved and retrieved from the database` (originalValues should be equal to values).
    ///
    /// UPDATE: resetting of the values has been enhanced (comparing to just invoking resetMetaState() on entity) with the functionality, for which the detailed comment is inside
    /// the method implementation.
    ///
    private static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> M resetMetaStateForCriteriaValidationPrototype(final M criteriaValidationPrototype, final Class<?> originalManagedType) {
        // standard resetting of meta-values: copies values into originalValues for all properties:
        criteriaValidationPrototype.resetMetaState();

        final Class<M> criteriaType = (Class<M>) criteriaValidationPrototype.getType();
        // For non-single entity-typed criteria properties (the properties with type List<String>, which were originated from entity-typed properties)
        //   there is a need to populate 'value' into 'originalValue' manually.
        // This is necessary due to the following:
        //     1) these properties have type List<String> and are treated as collectional in MetaProperty (see AbstractEntity's setMetaPropertyFactory method);
        //     2) originalValue is not set for collectional properties during resetMetaState() method (see MetaProperty's setOriginalValue method);
        //     3) but originalValue is still necessary for criteria entity validation.
        final List<Field> propFields = Finder.findProperties(criteriaType);
        for (final Field propField : propFields) {
            final String originalProperty = CriteriaReflector.getCriteriaProperty(criteriaType, propField.getName());
            if (List.class.isAssignableFrom(propField.getType()) && isMultiEntityTypedProperty(originalProperty, originalManagedType)) { // only List<String> is needed
                final MetaProperty<List<String>> metaProperty = criteriaValidationPrototype.getProperty(propField.getName());

                final Field originalValueField = Finder.findFieldByName(MetaPropertyFull.class, "originalValue");
                final boolean originalValueAccessible = originalValueField.isAccessible();
                originalValueField.setAccessible(true);
                try {
                    originalValueField.set(metaProperty, metaProperty.getValue()); // here 'value' is populated into 'originalValue' for non-single entity-typed criteria property
                    originalValueField.setAccessible(originalValueAccessible);
                } catch (IllegalArgumentException | IllegalAccessException e) {
                    originalValueField.setAccessible(originalValueAccessible);
                    logger.error(e.getMessage(), e);
                    throw new IllegalStateException(e);
                }
            }
        }
        return criteriaValidationPrototype;
    }

    /// Determines whether the property represents a) entity-typed property or b) crit-only 'multi' entity-typed property.
    ///
    /// if `true` -- this means that criterion, generated for that property, will be 'multi', if `false` -- it will be `single`.
    ///
    private static boolean isMultiEntityTypedProperty(final String property, final Class<?> managedType) {
        final boolean isEntityItself = "".equals(property); // empty property means "entity itself"
        final Class<?> propertyType = isEntityItself ? managedType : PropertyTypeDeterminator.determinePropertyType(managedType, property);
        final CritOnly critAnnotation = isEntityItself ? null : AnnotationReflector.getPropertyAnnotation(CritOnly.class, managedType, property);
        final boolean single = critAnnotation != null && Type.SINGLE.equals(critAnnotation.value());
        return EntityUtils.isEntityType(propertyType) && !single;
    }

    //----------------- CREATE CENTRE CONTEXT FOR CENTRE RUN METHOD ETC. (context config is available) -----------------//

    /// Creates centre context based on serialisation [CentreContextHolder] entity.
    ///
    /// Note: the control of which centreContext's parts should be initialised is provided by the server (using `contextConfig`), but the client also filters out the context parts
    /// that are not needed (the `centreContextHolder` will contain only desirable context parts).
    ///
    public static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> Optional<CentreContext<T, ?>> createCentreContext(
            final boolean disregardOriginallyProducedEntities,
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder,
            final User user,
            final ICriteriaGenerator critGenerator,
            final EntityFactory entityFactory,
            final CentreContextHolder centreContextHolder,
            final M criteriaEntity,
            final Optional<CentreContextConfig> contextConfig,
            final String chosenProperty,
            final ICentreConfigSharingModel sharingModel) {
        if (contextConfig.isPresent()) {
            final CentreContext<T, AbstractEntity<?>> context = new CentreContext<>();
            final CentreContextConfig config = contextConfig.get();
            if (config.withSelectionCrit) {
                context.setSelectionCrit(criteriaEntity);
            }
            if (config.withAllSelectedEntities || config.withCurrentEtity) {
                context.setSelectedEntities(!centreContextHolder.proxiedPropertyNames().contains("selectedEntities") ? (List<T>) centreContextHolder.getSelectedEntities() : new ArrayList<>());
            }
            if (config.withMasterEntity) {
                context.setMasterEntity(
                    restoreMasterFunctionalEntity(
                        disregardOriginallyProducedEntities,
                        webUiConfig,
                        companionFinder,
                        user,
                        critGenerator,
                        entityFactory,
                        centreContextHolder,
                        0,
                        sharingModel
                    )
                );
            }
            if (config.withChosenEntity) {
                context.setChosenEntity(centreContextHolder != null && !centreContextHolder.proxiedPropertyNames().contains(CHOSENENTITY_PROPERTY_NAME) ? centreContextHolder.getChosenEntity() : null);
            }
            if (config.withComputation()) {
                context.setComputation(config.computation.get());
            }
            context.setChosenProperty(chosenProperty);
            context.setCustomObject(centreContextHolder != null && !centreContextHolder.proxiedPropertyNames().contains("customObject") ? centreContextHolder.getCustomObject() : new HashMap<>());
            context.setInstanceBasedContinuation(centreContextHolder != null && !centreContextHolder.proxiedPropertyNames().contains(INSTANCEBASEDCONTINUATION_PROPERTY_NAME) ? centreContextHolder.getInstanceBasedContinuation() : null);
            return Optional.of(context);
        } else {
            return Optional.empty();
        }
    }

    //----------------- CREATE CENTRE CONTEXT FOR CENTRE-DEPENDENT FUNCTIONAL ENTITIES -----------------//

    /// Creates centre context based on the assets from [CentreContextHolder] serialisation entity.
    ///
    /// Note: the control of which centreContext's parts should be initialised is provided by the client
    /// (generated meta-information like 'requireSelectedEntities', 'requireMasterEntity' etc.).
    ///
    /// @param config the configuration of action for which this context is restored (used to restore computation function).
    ///                 It is not mandatory to specify this parameter as non-empty -- at this stage only centre actions
    ///                 are enabled with 'computation' part of the context.
    /// @param instanceBasedContinuation see [CentreContext#instanceBasedContinuation]
    ///
    public static <T extends AbstractEntity<?>> CentreContext<T, AbstractEntity<?>> createCentreContext(
            final AbstractEntity<?> masterContext,
            final List<AbstractEntity<?>> selectedEntities,
            final EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>> criteriaEntity,
            final Optional<EntityActionConfig> config,
            final String chosenProperty,
            final AbstractEntity<?> chosenEntity,
            final Map<String, Object> customObject,
            final AbstractEntity<?> instanceBasedContinuation
    ) {
        final CentreContext<T, AbstractEntity<?>> context = new CentreContext<>();
        context.setSelectionCrit(criteriaEntity);
        context.setSelectedEntities((List<T>) selectedEntities);
        context.setMasterEntity(masterContext);
        if (config.isPresent() && config.get().context.isPresent() && config.get().context.get().withComputation()) {
            context.setComputation(config.get().context.get().computation.get());
        }
        context.setChosenProperty(chosenProperty);
        context.setChosenEntity(chosenEntity);
        context.setCustomObject(customObject);
        context.setInstanceBasedContinuation(instanceBasedContinuation);
        return context;
    }

    //----------------- CRITERIA ENTITY CREATION -----------------//

    /// Creates selection criteria entity from [CentreContextHolder] entity (which contains modifPropsHolder).
    ///
    /// The criteria entity represents the last run in the client.
    /// It is created from the PREVIOUSLY_RUN diff string in the custom object of `centreContextHolder`.
    /// Actions on the results view always have the diff string, because the client shows this view only after a run.
    ///
    /// Front actions (`FunctionalActionKind.FRONT`) are on the selection criteria view.
    /// Their criteria entity represents the selection criteria that the user sees, even after a run.
    /// It is FRESH centre with the modifHolder of `centreContextHolder` applied, see `createFrontActionCriteriaEntity`.
    /// This holds for front actions of both standalone and embedded centres.
    /// In standard New and locator actions, selection criteria is the context part before `withComputation`.
    /// It is chosen because every centre has selection criteria. (refs https://github.com/fieldenms/tg/issues/2025)
    ///
    /// Other actions have no diff string if the centre has not been run in the client.
    /// This is also the case after moving to another configuration, until it is run.
    /// Their criteria entity is then created from FRESH centre, see `createPreviouslyRunCriteriaEntity`.
    /// Without a run, the client shows only the selection criteria view.
    /// Its other actions that require selection criteria are configuration actions.
    /// These are New, Duplicate, Load, Edit, Delete, Configure and Save.
    /// They use the criteria entity for its functions, such as saving or loading configurations.
    /// They apply the modifHolder of `centreContextHolder` to FRESH centre (see `CentreConfigUtils.applyCriteria`).
    /// They do not query the criteria entity.
    ///
    /// A tiny hyperlink keeps the context of the user who created it, and may be opened by another user.
    /// FRESH centre is therefore taken from the user who opens it, if that user has it.
    /// Otherwise, the default centre is used.
    /// Nothing is saved for that user.
    /// Tiny hyperlinks created before the diff string was introduced have no diff string either.
    ///
    /// Creating a query from the criteria entity requires it to be valid, whichever centre it is created from.
    /// Otherwise, the query fails with its validation result, see `EntityQueryCriteria.setBeforeQuerying`.
    /// A restored last run comes from the client, and may have become invalid after the run.
    /// FRESH centre may hold invalid criteria too, such as an entity-typed criterion whose value failed validation.
    /// Actions that do not query the criteria work, even if they are invalid.
    /// Without a diff string, querying the criteria of an action other than a front action also logs a warning.
    /// See [#WARN_PREVIOUSLY_RUN_DIFF_STRING_MISSING].
    ///
    public static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> M createCriteriaEntityForContext(
        final CentreContextHolder centreContextHolder,
        final ICompanionObjectFinder companionFinder,
        final User user,
        final ICriteriaGenerator critGenerator,
        final IWebUiConfig webUiConfig,
        final EntityFactory entityFactory,
        final ICentreConfigSharingModel sharingModel) {

        if (centreContextHolder.getCustomObject().get("@@miType") == null || isEmpty(!centreContextHolder.proxiedPropertyNames().contains("modifHolder") ? centreContextHolder.getModifHolder() : new HashMap<String, Object>())) {
            return null;
        }
        final Class<? extends MiWithConfigurationSupport<?>> miType = (Class<? extends MiWithConfigurationSupport<?>>)
                ClassesRetriever.findClass((String) centreContextHolder.getCustomObject().get("@@miType"));
        final String saveAsNameString = (String) centreContextHolder.getCustomObject().get("@@saveAsName");
        final Optional<String> saveAsName = "".equals(saveAsNameString) ? empty() : of(saveAsNameString);

        final var frontAction = isFrontAction(centreContextHolder);
        final var previouslyRunDiffString = (String) centreContextHolder.getCustomObject().get(PREVIOUSLY_RUN_DIFF_STRING_KEY);
        final M criteriaEntity = frontAction
            ? createFrontActionCriteriaEntity(
                centreContextHolder.getModifHolder(),
                companionFinder,
                critGenerator,
                miType,
                saveAsName,
                user,
                webUiConfig,
                sharingModel
            )
            : createPreviouslyRunCriteriaEntity(
                previouslyRunDiffString,
                companionFinder,
                critGenerator,
                miType,
                saveAsName,
                user,
                webUiConfig,
                sharingModel
            );
        criteriaEntity.setCentreContextHolder(centreContextHolder);
        criteriaEntity.setBeforeQuerying(() -> {
            if (!frontAction && previouslyRunDiffString == null) {
                logger.warn(() -> WARN_PREVIOUSLY_RUN_DIFF_STRING_MISSING.formatted(
                    describeAction(centreContextHolder, webUiConfig),
                    miType.getSimpleName(),
                    user.getKey()
                ));
            }
            validateForQuerying(criteriaEntity);
        });
        criteriaEntity.setExportQueryRunner(
            customObject -> stream(
                webUiConfig,
                user,
                entityFactory,
                companionFinder,
                critGenerator,
                centreContextHolder,
                criteriaEntity,
                customObject,
                sharingModel
            )
        );
        return criteriaEntity;
    }

    /// Determines whether `centreContextHolder` is the context of a front action of a centre.
    ///
    private static boolean isFrontAction(final CentreContextHolder centreContextHolder) {
        return FRONT.name().equals(centreContextHolder.getCustomObject().get(ACTION_KIND_KEY));
    }

    /// A method to stream entities based on the centre query, including various transformations such as custom properties etc.
    /// It is used as part of initialisation for an export query runner.
    ///
    private static <T extends AbstractEntity<?>> Stream<AbstractEntity<?>> stream(
        final IWebUiConfig webUiConfig,
        final User user,
        final EntityFactory entityFactory,
        final ICompanionObjectFinder companionFinder,
        final ICriteriaGenerator critGenerator,

        final CentreContextHolder centreContextHolder,
        final EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>> criteriaEntity,
        final Map<String, Object> adhocParams,
        final ICentreConfigSharingModel sharingModel) {

        final EntityCentre<AbstractEntity<?>> centre = (EntityCentre<AbstractEntity<?>>) webUiConfig.getCentres().get(criteriaEntity.miType());
        adhocParams.putAll(centreContextHolder.getCustomObject());
        // At this stage (during exporting of centre data) appliedCriteriaEntity is the criteria entity of the action context.
        // For actions on the results view, it represents the last run in the client, see `createCriteriaEntityForContext`.
        // These criteria may have become invalid since the run, and querying them then fails with their validation result.
        final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> appliedCriteriaEntity = (EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>>) criteriaEntity;

        // Build dynamic properties object
        final List<Pair<ResultSetProp<AbstractEntity<?>>, Optional<CentreContext<AbstractEntity<?>, ?>>>> resPropsWithContext = CriteriaResource.getDynamicResultProperties(
                centre,
                webUiConfig,
                companionFinder,
                user,
                critGenerator,
                entityFactory,
                centreContextHolder,
                appliedCriteriaEntity,
                sharingModel);

        final Stream<AbstractEntity<?>> stream = createCriteriaMetaValuesCustomObjectWithStream(
            adhocParams,
            complementCriteriaEntityBeforeRunning( // complements appliedCriteriaEntity instance
                appliedCriteriaEntity,
                webUiConfig,
                companionFinder,
                user,
                critGenerator,
                entityFactory,
                centreContextHolder,
                sharingModel
            ),
            createDynamicPropertiesForExport(centre, resPropsWithContext)
        );
        final Stream<AbstractEntity<?>> entities = enhanceResultEntitiesWithCustomPropertyValues(
                centre,
                centre.getCustomPropertiesDefinitions(),
                centre.getCustomPropertiesAsignmentHandler(),
                stream);

        return enhanceResultEntitiesWithDynamicPropertyValues(entities, resPropsWithContext);
    }

    /// Complements `criteriaEntity` with some items those are necessary for fully fledged running / exporting.
    ///
    /// The main and most important item is [IQueryEnhancer] with its [CentreContext]. This item impacts the number of returned instances.
    /// The context restoration will only occur iff there is [IQueryEnhancer] assigned to Centre DSL configuration with some context defined (see [#setQueryEnhancer(Class,CentreContextConfig)]).
    ///
    /// There is also a similar item impacting returned instances count — `createdByUserConstraint`.
    /// This is only applicable iff there is [IGenerator] configuration assigned to Centre DSL configuration (see [#withGenerator(Class,Class)]).
    ///
    /// It is also important to use full fetch model to get proper entities' graph on running / exporting.
    /// This should include not only all Centre DSL columns,
    /// but also fetch parts from [#setFetchProvider(ua.com.fielden.platform.entity.fetch.IFetchProvider)] and [#withTooltip(CharSequence)] APIs.
    ///
    public static <T extends AbstractEntity<?>> EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>
    complementCriteriaEntityBeforeRunning(
        final EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>> criteriaEntity,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder,
        final User user,
        final ICriteriaGenerator critGenerator,
        final EntityFactory entityFactory,
        final CentreContextHolder centreContextHolder,
        final ICentreConfigSharingModel sharingModel)
    {
        final EntityCentre<T> centre = (EntityCentre<T>) webUiConfig.getCentres().get(criteriaEntity.miType()); // get Centre DSL configuration for 'criteriaEntity'
        criteriaEntity.getGeneratedEntityController().setEntityType(criteriaEntity.getEntityClass()); // provide entity type to be able to run generated centres (with calculated properties, like totals)

        centre.getAdditionalFetchProvider().ifPresent(criteriaEntity::setAdditionalFetchProvider); // additional fetch provider should be set if present in Centre DSL
        centre.getAdditionalFetchProviderForTooltipProperties().ifPresent(criteriaEntity::setAdditionalFetchProviderForTooltipProperties); // tooltip props fetch provider should be set if there are such properties in Centre DSL

        createQueryEnhancerAndContext(
            webUiConfig,
            companionFinder,
            user,
            critGenerator,
            entityFactory,
            centreContextHolder,
            centre.getQueryEnhancerConfig(),
            criteriaEntity,
            sharingModel
        ).ifPresent(qeac -> criteriaEntity.setAdditionalQueryEnhancerAndContext(qeac.getKey(), qeac.getValue())); // query enhancer and its optional context should be set if present in Centre DSL

        // If exporting / running occurs on the centre that warrants data generation, then check if a generator was provided for an entity centre configuration.

        // There could be cases where the generated data and the queried data would have different types.
        // For example, the queried data could be modelled by a synthesized entity that includes a subquery based on some generated data.
        // In such cases, it is not possible to enhance the final query with a user related condition automatically.
        // This should be the responsibility of the application developer to properly construct a subquery that is based on the generated data.
        // The query will be enhanced with condition `createdBy=currentUser` if `GeneratorTypes().isPresent()` and `generatorEntityType` equal to the type of queried data
        // (otherwise end-developer should do that manually using queryEnhancer or synthesized model).
        if (centre.getGeneratorTypes().isPresent() && centre.getGeneratorTypes().get().getKey().equals(getEntityType(criteriaEntity.miType()))) {
            criteriaEntity.setCreatedByUserConstraint(user);
        }
        return criteriaEntity;
    }

    private static List<List<DynamicColumnForExport>> createDynamicPropertiesForExport(final EntityCentre<AbstractEntity<?>> centre, final List<Pair<ResultSetProp<AbstractEntity<?>>, Optional<CentreContext<AbstractEntity<?>, ?>>>> resPropsWithContext) {
        final List<List<DynamicColumnForExport>> dynamicColumns = new ArrayList<>();
        resPropsWithContext.forEach(resPropWithContext -> {
            centre.getDynamicColumnBuilderFor(resPropWithContext.getKey()).ifPresent(colBuilder -> {
                colBuilder.getColumnsConfig(resPropWithContext.getValue()).ifPresent(config -> dynamicColumns.add(config.buildToExport()));
            });
        });
        return dynamicColumns;
    }

    /// Creates selection criteria entity of the last run in the client, from `previouslyRunDiffString` that the client keeps.
    /// The criteria entity keeps `previouslyRunDiffString`, so that adjusting the centre also adjusts the diff string.
    ///
    /// The diff string comes from the client, so the restored criteria entity must be valid to be queried.
    /// This is as on refresh and navigate.
    /// `createCriteriaEntityForContext` makes creating a query from invalid criteria fail with their validation result.
    /// Actions that do not query them work even if they became invalid after the run.
    /// Such actions are configuration actions and Customise Columns.
    /// Authorisation of the criteria is performed when a query is created from them.
    /// See `EntityQueryCriteriaUtils.createCompletedQuery`.
    ///
    /// If the centre has not been run in the client, `previouslyRunDiffString` is `null`.
    /// The criteria entity is then created from FRESH centre of `user` if it exists.
    /// Otherwise, it is created from the default centre.
    /// Nothing is saved, see `CentreUpdater.findFreshCentreOrDefault`.
    /// See `createCriteriaEntityForContext` for the actions without a diff string.
    ///
    static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> M createPreviouslyRunCriteriaEntity(
        final String previouslyRunDiffString,
        final ICompanionObjectFinder companionFinder,
        final ICriteriaGenerator critGenerator,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final User user,
        final IWebUiConfig webUiConfig,
        final ICentreConfigSharingModel sharingModel
    ) {
        final var previouslyRunCentre = previouslyRunDiffString != null
            ? restorePreviouslyRunCentre(previouslyRunDiffString, miType, webUiConfig, companionFinder)
            : findFreshCentreOrDefault(user, miType, saveAsName, webUiConfig, companionFinder);
        final M previouslyRunCriteriaEntity = createCriteriaValidationPrototype(
            miType,
            saveAsName,
            previouslyRunCentre,
            companionFinder,
            critGenerator,
            0L,
            user,
            webUiConfig,
            sharingModel
        );
        previouslyRunCriteriaEntity.setPreviouslyRunDiffString(previouslyRunDiffString);
        return previouslyRunCriteriaEntity;
    }

    /// Throws the validation result of `criteriaEntity`, if it is invalid.
    /// It runs before a query is created from the criteria of an action context.
    ///
    private static void validateForQuerying(final EnhancedCentreEntityQueryCriteria<?, ?> criteriaEntity) {
        final var validationResult = criteriaEntity.isValid();
        if (!validationResult.isSuccessful()) {
            throw validationResult;
        }
    }

    /// Describes the action of `centreContextHolder` for a log message.
    /// It is the short description of the action, if the action has one, and the kind of the action otherwise.
    ///
    private static String describeAction(final CentreContextHolder centreContextHolder, final IWebUiConfig webUiConfig) {
        return restoreActionConfig(webUiConfig, centreContextHolder)
            .flatMap(actionConfig -> actionConfig.shortDesc)
            .orElse((String) centreContextHolder.getCustomObject().get(ACTION_KIND_KEY));
    }

    /// Creates selection criteria entity of a front action, which represents the selection criteria that the user sees.
    /// It is created from FRESH centre of `user` if it exists, and from the default centre otherwise.
    /// Then `modifiedPropertiesHolder` is applied to it, which carries the criteria edited, but not yet validated.
    /// Nothing is saved, see `CentreUpdater.findFreshCentreOrDefault`.
    ///
    /// Applying `modifiedPropertiesHolder` validates the criteria.
    /// An invalid criterion keeps its error in the criteria entity, which is still created.
    /// The criteria on screen may be incomplete, for example with required criteria not yet filled.
    /// Most front actions do not use them.
    /// Creating a query from invalid criteria fails with their validation result, see `createCriteriaEntityForContext`.
    /// A producer or companion that reads criteria values without a query should check `isValid()` first.
    ///
    /// A criterion in `modifiedPropertiesHolder` may have been removed or renamed after the context was stored.
    /// This is the case for a tiny hyperlink created before the change.
    /// Such criteria are ignored, and the other criteria of `modifiedPropertiesHolder` are applied, see `withoutRemovedCriteria`.
    /// [#WARN_FRONT_ACTION_CRITERIA_IGNORED] is logged then.
    /// Loading FRESH centre ignores removed criteria in the same way (see `CentreUpdater`).
    ///
    /// A criterion may also keep its name, but change its type, so that its stored value cannot be assigned to it.
    /// Such a criterion keeps its value of FRESH centre, and [#WARN_FRONT_ACTION_CRITERION_NOT_APPLIED] is logged with the exception.
    /// The other criteria are applied, as when a tiny hyperlink restores the properties of a master (see `TinyHyperlinkResource`).
    /// Other failures are thrown as they are.
    ///
    static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> M createFrontActionCriteriaEntity(
        final Map<String, Object> modifiedPropertiesHolder,
        final ICompanionObjectFinder companionFinder,
        final ICriteriaGenerator critGenerator,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final User user,
        final IWebUiConfig webUiConfig,
        final ICentreConfigSharingModel sharingModel
    ) {
        final var freshCentre = findFreshCentreOrDefault(user, miType, saveAsName, webUiConfig, companionFinder);
        // The criteria entity is generated here only for its type, which has a property for every criterion value of the centre.
        // Its generated class is cached, so the criteria entity created by `applyModifHolder` reuses it.
        final var criteriaType = critGenerator.generateCentreQueryCriteria(freshCentre).getType();
        final var existingAndRemovedCriteria = withoutRemovedCriteria(modifiedPropertiesHolder, freshCentre, getEntityType(miType), criteriaType);
        if (!existingAndRemovedCriteria._2.isEmpty()) {
            logger.warn(() -> WARN_FRONT_ACTION_CRITERIA_IGNORED.formatted(miType.getSimpleName(), user.getKey(), existingAndRemovedCriteria._2));
        }
        final PropertyAssignmentErrorHandler criterionKeepsFreshValue = (_, criterion, _, error) ->
            logger.warn(() -> WARN_FRONT_ACTION_CRITERION_NOT_APPLIED.formatted(criterion, miType.getSimpleName(), user.getKey()), error);
        return applyModifHolder(
            freshCentre,
            existingAndRemovedCriteria._1,
            criterionKeepsFreshValue,
            companionFinder,
            critGenerator,
            miType,
            saveAsName,
            user,
            webUiConfig,
            sharingModel
        );
    }

    /// Returns `modifiedPropertiesHolder` without the criteria that `centre` no longer has, and the names under which they were ignored.
    ///
    /// The holder names a criterion in three places, which are filtered as follows:
    /// - a value is kept if `criteriaType` has a property of its name, e.g., `userRole_desc`, or `…_from` and `…_to` of a range criterion;
    /// - a meta-value is kept if its property is a criterion of `centre` for `root`, e.g., `desc`;
    /// - a touched property is kept if `criteriaType` has it, as it names a value.
    ///
    /// All other entries, such as the version, are kept as they are.
    ///
    private static T2<Map<String, Object>, SortedSet<String>> withoutRemovedCriteria(
        final Map<String, Object> modifiedPropertiesHolder,
        final ICentreDomainTreeManagerAndEnhancer centre,
        final Class<AbstractEntity<?>> root,
        final Class<?> criteriaType
    ) {
        final var criteria = centre.getFirstTick().checkedProperties(root);
        final var existingCriteria = new LinkedHashMap<String, Object>();
        final var removedCriteria = new TreeSet<String>();
        modifiedPropertiesHolder.forEach((name, value) -> {
            if ("@@metaValues".equals(name) && value instanceof Map<?, ?> metaValues) {
                final var existingMetaValues = new LinkedHashMap<Object, Object>();
                metaValues.forEach((property, propertyMetaValues) -> {
                    if (criteria.contains(property)) {
                        existingMetaValues.put(property, propertyMetaValues);
                    } else {
                        removedCriteria.add(String.valueOf(property));
                    }
                });
                existingCriteria.put(name, existingMetaValues);
            } else if ("@@touchedProps".equals(name) && value instanceof List<?> touchedProps) {
                final var existingTouchedProps = new ArrayList<Object>();
                touchedProps.forEach(touchedProp -> {
                    if (Finder.isPropertyPresent(criteriaType, String.valueOf(touchedProp))) {
                        existingTouchedProps.add(touchedProp);
                    } else {
                        removedCriteria.add(String.valueOf(touchedProp));
                    }
                });
                existingCriteria.put(name, existingTouchedProps);
            } else if (name.equals(AbstractEntity.ID) || name.equals(AbstractEntity.VERSION) || name.startsWith("@") || Finder.isPropertyPresent(criteriaType, name)) {
                existingCriteria.put(name, value);
            } else {
                removedCriteria.add(name);
            }
        });
        return t2(existingCriteria, removedCriteria);
    }

    /// Creates selection criteria entity from `modifPropsHolder`.
    ///
    /// IMPORTANT WARNING: avoids centre config self-conflict checks; ONLY TO BE USED NOT IN ANOTHER SessionRequired TRANSACTION SCOPE.
    ///
    protected static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> M createCriteriaEntityWithoutConflicts(
        final Map<String, Object> modifiedPropertiesHolder,
        final ICompanionObjectFinder companionFinder,
        final ICriteriaGenerator critGenerator,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final User user,
        final IWebUiConfig webUiConfig,
        final ICentreConfigSharingModel sharingModel
    ) {
        if (isEmpty(modifiedPropertiesHolder)) {
            throw new IllegalArgumentException("ModifiedPropertiesHolder should not be empty during invocation of fully fledged criteria entity creation.");
        }

        // load / update fresh centre if it is not loaded yet / stale
        final var originalCdtmae = updateCentre(
            user,
            miType,
            FRESH_CENTRE_NAME,
            saveAsName,
            webUiConfig,
            companionFinder
        );
        final M appliedCriteriaEntity = applyModifHolder(
            originalCdtmae,
            modifiedPropertiesHolder,
            PropertyAssignmentErrorHandler.standard,
            companionFinder,
            critGenerator,
            miType,
            saveAsName,
            user,
            webUiConfig,
            sharingModel
        );

        // need to commit changed fresh centre after modifiedPropertiesHolder has been applied!
        commitCentreWithoutConflicts(user, miType, FRESH_CENTRE_NAME, saveAsName, originalCdtmae, null /* newDesc */, webUiConfig, companionFinder);
        return appliedCriteriaEntity;
    }

    /// Creates selection criteria entity from `centre`, and applies `modifiedPropertiesHolder` to it.
    /// The values and meta-values of `modifiedPropertiesHolder` change `centre` in memory, and nothing is saved.
    /// `errorHandler` handles a value of `modifiedPropertiesHolder` that cannot be assigned to its criterion.
    ///
    private static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> M applyModifHolder(
        final ICentreDomainTreeManagerAndEnhancer centre,
        final Map<String, Object> modifiedPropertiesHolder,
        final PropertyAssignmentErrorHandler errorHandler,
        final ICompanionObjectFinder companionFinder,
        final ICriteriaGenerator critGenerator,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final User user,
        final IWebUiConfig webUiConfig,
        final ICentreConfigSharingModel sharingModel
    ) {
        applyMetaValues(centre, getEntityType(miType), modifiedPropertiesHolder);
        final M validationPrototype = createCriteriaValidationPrototype(
            miType,
            saveAsName,
            centre,
            companionFinder,
            critGenerator,
            maybeVersion(modifiedPropertiesHolder).getAsLong(),
            user,
            webUiConfig,
            sharingModel
        );
        return constructCriteriaEntityAndResetMetaValues(
            modifiedPropertiesHolder,
            validationPrototype,
            getOriginalManagedType(validationPrototype.getType(), centre),
            errorHandler,
            companionFinder
        ).getKey();
    }

    /// Returns `true` in case where `modifiedPropertiesHolder` is empty and should not be used for `criteriaValidationPrototype` application, `false` otherwise.
    ///
    public static boolean isEmpty(final Map<String, Object> modifiedPropertiesHolder) {
        // TODO improve implementation?
        return !modifiedPropertiesHolder.containsKey(AbstractEntity.VERSION);
    }

    /// Constructs the criteria entity from the client envelope and resets the original values of the entity to be equal to the values.
    ///
    /// The envelope contains special version of entity called `modifiedPropertiesHolder`,
    /// which has only modified properties and potentially some custom stuff with `@` sign as the prefix.
    /// All custom properties will be disregarded, but can be used later from the returning map.
    ///
    /// All normal properties will be applied in `validationPrototype`.
    /// `errorHandler` handles a property that cannot be assigned.
    ///
    /// @return applied `validationPrototype` and `modifiedPropertiesHolder` map
    ///
    private static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> Pair<M, Map<String, Object>> constructCriteriaEntityAndResetMetaValues(final Map<String, Object> modifiedPropertiesHolder, final M validationPrototype, final Class<?> originalManagedType, final PropertyAssignmentErrorHandler errorHandler, final ICompanionObjectFinder companionFinder) {
        return new Pair<>(
                resetMetaStateForCriteriaValidationPrototype(
                        EntityResourceUtils.apply(modifiedPropertiesHolder, validationPrototype, errorHandler, companionFinder),
                        originalManagedType
                ),
                modifiedPropertiesHolder//
        );
    }

    /// Updates FRESH / SAVED versions of configuration for `user` from upstream configuration if it exists.
    /// Returns upstream configuration.
    ///
    /// This method safely checks whether FRESH / SAVED configs exist.
    /// They should, if prior isInherited check was true.
    /// However, in highly concurrent system `user` could have performed deletion of current configuration (very unlikely).
    ///
    /// IMPORTANT:
    ///  - In this method `saveAsName` of inherited configuration may be changed to the one from upstream configuration.
    ///  - In this case this new `saveAsName` must be taken from returning argument and used for further calculations and for returning to the client application.
    ///
    /// @param checkChanges optional function to check whether there are local changes; if they are — not update FRESH from upstream; if no such check is needed i.e. empty function is passed (e.g. when discarding) — force FRESH centre updating
    ///
    public static Optional<EntityCentreConfig> updateInheritedFromShared(
        final String configUuid,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final User user,
        final ICompanionObjectFinder companionFinder,
        final Optional<Supplier<Boolean>> checkChanges
    ) {
        return findConfigOptByUuid(configUuid, miType, SAVED_CENTRE_NAME, companionFinder)
               .map(upstreamConfig -> updateInheritedFromShared(upstreamConfig, miType, saveAsName, user, companionFinder, checkChanges));
    }

    /// Updates FRESH / SAVED versions of configuration for `user` from upstream configuration.
    /// Returns upstream configuration back.
    ///
    /// This method safely checks whether FRESH / SAVED configs exist.
    /// They should, if prior isInherited check was true.
    /// However, in highly concurrent system `user` could have performed deletion of current configuration (very unlikely).
    ///
    /// IMPORTANT:
    /// - In this method `saveAsName` of inherited configuration may be changed to the one from upstream configuration.
    /// - In this case this new `saveAsName` must be taken from returning argument and used for further calculations and for returning to the client application.
    ///
    /// @param checkChanges optional function to check whether there are local changes; if they are — not update FRESH from upstream; if no such check is needed i.e. empty function is passed (e.g. when discarding) — force FRESH centre updating
    ///
    public static EntityCentreConfig updateInheritedFromShared(
        final EntityCentreConfig upstreamConfig,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final User user,
        final ICompanionObjectFinder companionFinder,
        final Optional<Supplier<Boolean>> checkChanges
    ) {
        final var upstreamTitle = obtainTitleFrom(upstreamConfig.getTitle(), SAVED_CENTRE_NAME);
        final Optional<String> changedTitle = !equalsEx(upstreamTitle, saveAsName.get()) ? of(upstreamTitle) : empty();
        final EntityCentreConfigCo co$EntityCentreConfig = companionFinder.find(EntityCentreConfig.class);
        final Function<String, Function<Supplier<Optional<Boolean>>, Consumer<Supplier<String>>>> overrideConfigBodyFor = name -> calcRunAutomaticallyOpt -> calcDesc ->
            findConfigOpt(
                miType,
                user,
                NAME_OF.apply(name).apply(saveAsName),
                companionFinder,
                // Contains 'title' / 'desc' inside fetch model.
                FETCH_CONFIG_AND_INSTRUMENT.with("configBody").with("runAutomatically")
            )
            .ifPresent(config -> {
                final String desc = calcDesc.get();
                if (desc != null) {
                    config.setDesc(desc);
                }
                calcRunAutomaticallyOpt.get().ifPresent(runAutomatically -> config.setRunAutomatically(runAutomatically));
                // Update title of configuration from upstream if it has changed.
                changedTitle.ifPresent(ct -> config.setTitle(NAME_OF.apply(name).apply(of(ct))));
                co$EntityCentreConfig.saveWithRetry(config.setConfigBody(upstreamConfig.getConfigBody()));
            });
        final Function<String, Consumer<String>> overrideConfigTitleFor = name -> ct -> findConfigOpt(
            miType,
            user,
            NAME_OF.apply(name).apply(saveAsName),
            companionFinder,
            FETCH_CONFIG_AND_INSTRUMENT /*contains 'title' inside fetch model*/
        ).ifPresent(config ->
            co$EntityCentreConfig.saveWithRetry(config.setTitle(NAME_OF.apply(name).apply(of(ct))))
        );
        final boolean notUpdateFresh = checkChanges.map(check -> check.get()).orElse(FALSE);
        // update SAVED surrogate configuration; always
        overrideConfigBodyFor.apply(SAVED_CENTRE_NAME)
            .apply(() -> empty())
            .accept(() -> null);
        if (!notUpdateFresh) {
            // update FRESH surrogate configuration; if there are no local changes or if local changes are irrelevant (DISCARD)
            overrideConfigBodyFor.apply(FRESH_CENTRE_NAME)
                // upstreamConfig exists; its FRESH counterpart too -- no need to provide webUiConfig (first 'null') for getting default runAutomatically values;
                // also no need to provide selectionCrit (second 'null') for checking whether upstreamConfig is inherited - it can never be inherited transitively
                .apply(() -> of(updateCentreRunAutomatically(upstreamConfig.getOwner(), miType, of(upstreamTitle), companionFinder, null, null)))
                .accept(() -> updateCentreDesc(upstreamConfig.getOwner(), miType, of(upstreamTitle), companionFinder));
        } else {
            // update FRESH surrogate configuration; only if upstream title has been changed
            changedTitle.ifPresent(ct -> overrideConfigTitleFor.apply(FRESH_CENTRE_NAME).accept(ct));
        }
        return upstreamConfig;
    }

}
