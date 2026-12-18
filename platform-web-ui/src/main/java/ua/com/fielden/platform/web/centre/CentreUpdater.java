package ua.com.fielden.platform.web.centre;

import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.dashboard.DashboardRefreshFrequency;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.IAddToResultTickManager;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer;
import ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.entity.query.fluent.EntityQueryProgressiveInterfaces.ICompoundCondition0;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.entity_centre.mnemonics.DateRangePrefixEnum;
import ua.com.fielden.platform.entity_centre.mnemonics.MnemonicEnum;
import ua.com.fielden.platform.entity_centre.review.DynamicQueryBuilder;
import ua.com.fielden.platform.entity_centre.review.criteria.EnhancedCentreEntityQueryCriteria;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.serialisation.exceptions.SerialisationException;
import ua.com.fielden.platform.types.Money;
import ua.com.fielden.platform.ui.config.EntityCentreConfig;
import ua.com.fielden.platform.ui.config.EntityCentreConfigCo;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.utils.Pair;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.interfaces.DeviceProfile;

import java.math.BigDecimal;
import java.util.*;
import java.util.Map.Entry;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static java.lang.Math.clamp;
import static java.lang.String.format;
import static java.lang.System.currentTimeMillis;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Arrays.stream;
import static java.util.Objects.requireNonNull;
import static java.util.Optional.*;
import static java.util.function.Function.identity;
import static java.util.regex.Pattern.quote;
import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toSet;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering.*;
import static ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering.valueOf;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTree.*;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY_NOT_ASSIGNED;
import static ua.com.fielden.platform.entity.AbstractPersistentEntity.LAST_UPDATED_BY;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.*;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.fetch;
import static ua.com.fielden.platform.error.Result.failure;
import static ua.com.fielden.platform.error.Result.failuref;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.determinePropertyType;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.CollectionUtil.mapOf;
import static ua.com.fielden.platform.utils.EntityUtils.*;
import static ua.com.fielden.platform.web.centre.CentreConfigUtils.findLoadableConfig;
import static ua.com.fielden.platform.web.centre.CentreConfigUtils.isLink;
import static ua.com.fielden.platform.web.centre.CentreDiffSerialiser.CENTRE_DIFF_SERIALISER;
import static ua.com.fielden.platform.web.centre.CentreUpdater.MetaValueType.*;
import static ua.com.fielden.platform.web.centre.CentreUpdaterUtils.*;
import static ua.com.fielden.platform.web.centre.CentreUtils.isFreshCentreChanged;
import static ua.com.fielden.platform.web.centre.WebApiUtils.LINK_CONFIG_TITLE;
import static ua.com.fielden.platform.web.utils.EntityResourceUtils.*;

/// Represents a set of utility methods for updating / committing of surrogate centres, 'fresh' and 'saved'.
///
/// Every surrogate centre has its own diff centre.
/// It is saved into the database by `commitCentreWithoutConflicts` or `commitCentreDiffWithoutConflicts`.
///
public class CentreUpdater {
    private static final Logger logger = getLogger(CentreUpdater.class);
    
    /**
     * Message that marks own save-as configuration when it was inherited from base / shared but was disconnected; this occurs if upstream config is deleted, base upstream config is renamed or shared upstream config is made unshared.
     */
    private static final String UPSTREAM_CONFIG_DISCONNECTED_MESSAGE = "<i>was shared, removed by user</i>";
    
    private static final String DIFFERENCES_SUFFIX = "__________DIFFERENCES";
    
    public static final String FRESH_CENTRE_NAME = "__________FRESH";
    public static final String SAVED_CENTRE_NAME = "__________SAVED";
    
    /// The message of the failure to restore a PREVIOUSLY_RUN centre from the diff string that the client keeps.
    /// It is used when the client sent no diff string, or a string that is not a centre diff.
    ///
    public static final String ERR_PREVIOUSLY_RUN_NOT_AVAILABLE = "Reload app. Last run unavailable.";
    
    /**
     * A type of meta values.
     *
     * @author TG Team
     *
     */
    enum MetaValueType {
        VALUE, VALUE2, EXCLUSIVE, EXCLUSIVE2, OR_NULL, NOT, OR_GROUP,
        DATE_PREFIX, DATE_MNEMONIC, AND_BEFORE, WIDTH, GROW_FACTOR,
        AUTOCOMPLETE_ACTIVE_ONLY, DYNAMIC_LAST_SEEN
    }
    
    /**
     * Granular property-based key of diff values those include values pertaining to both selection-criteria (value and value2, exclusive, date mnemonics etc.) and result-set (column widths, grow-factors etc.). This key always exists.
     */
    private static final String PROPERTIES = "PROPERTIES";
    /**
     * Key of diff pertaining to result-set column visibility and order. Contains all snapshot and exists only if visibility / order is changed.
     */
    static final String VISIBILITY_AND_ORDER = "VISIBILITY_AND_ORDER";
    /**
     * Key of diff pertaining to result-set sorting. Result-set can be sorted by 'invisible' columns. Contains all snapshot and exists only if sorting is changed.
     */
    static final String SORTING = "SORTING";
    /**
     * Key of diff pertaining to result-set page capacity.
     */
    static final String PAGE_CAPACITY = "PAGE_CAPACITY";
    /**
     * Key of diff pertaining to result-set visible rows count.
     */
    static final String VISIBLE_ROWS_COUNT = "VISIBLE_ROWS_COUNT";
    /**
     * Key of diff pertaining to result-set number of header lines.
     */
    static final String NUMBER_OF_HEADER_LINES = "NUMBER_OF_HEADER_LINES";
    
    /**
     * Key of diff pertaining to entity centre's preferred view.
     */
    static final String PREFERRED_VIEW = "PREFERRED_VIEW";
    
    /* Following functions are used for conversion of criteria values to / from strings. Some implementations could have been used directly but left here for clarity and consistency. */
    static final String ID_PREFIX = "__________ID__________";
    private static final Function<DateRangePrefixEnum, String> DATE_PREFIX_TO_STRING = DateRangePrefixEnum::name;
    private static final Function<String, DateRangePrefixEnum> STRING_TO_DATE_PREFIX = DateRangePrefixEnum::valueOf;
    private static final Function<MnemonicEnum, String> DATE_MNEMONIC_TO_STRING = MnemonicEnum::name;
    private static final Function<String, MnemonicEnum> STRING_TO_DATE_MNEMONIC = MnemonicEnum::valueOf;
    private static final Function<Long, Date> LONG_TO_DATE = Date::new;
    private static final Function<Date, Long> DATE_TO_LONG = Date::getTime;
    private static final Function<Object, String> TO_STRING = Object::toString;
    private static final Function<String, Integer> STRING_TO_INTEGER = Integer::valueOf;
    private static final Function<String, Long> STRING_TO_LONG = Long::valueOf;
    private static final Function<String, BigDecimal> STRING_TO_BIG_DECIMAL = BigDecimal::new;
    private static final Function<String, Currency> STRING_TO_CURRENCY = Currency::getInstance;
    private static final Function<Money, Map<String, Object>> MONEY_TO_MAP = money ->
        money.getTaxPercent() != null
            ? mapOf(t2("amount", TO_STRING.apply(money.getAmount())), t2("taxPercent", TO_STRING.apply(money.getTaxPercent())), t2("currency", TO_STRING.apply(money.getCurrency())))
            : mapOf(t2("amount", TO_STRING.apply(money.getAmount())), t2("currency", TO_STRING.apply(money.getCurrency())));
    private static final Function<Map<String, Object>, Money> MAP_TO_MONEY = map -> 
        map.containsKey("taxPercent") 
            ? new Money(STRING_TO_BIG_DECIMAL.apply((String) map.get("amount")), STRING_TO_INTEGER.apply((String) map.get("taxPercent")), STRING_TO_CURRENCY.apply((String) map.get("currency")))
            : new Money(STRING_TO_BIG_DECIMAL.apply((String) map.get("amount")), STRING_TO_CURRENCY.apply((String) map.get("currency")));
    private static final Function<AbstractEntity<?>, String> ENTITY_TO_STRING = entity -> entityWithMocksToString((ent) -> {
        if (isPersistentEntityType(ent.getType()) || isSyntheticBasedOnPersistentEntityType(ent.getType()) || isUnionEntityType(ent.getType())) {
            if (ent.getId() == null) {
                // Usually persistent (or synthetic based on persistent) entities should have IDs when conversion to diff object is performed.
                // However we have two edge-cases here.
                // The first edge-case is where old configurations convert to new ones:
                //     old 'not found mocks' are not recognised (in method entityWithMocksToString above) and fall into category as UNKNOWN not found mock.
                // Other edge-case is much more important: consider @SkipEntityExists property that creates ad-hoc inside overridden findByKeyAndFetch method.
                //     We need to treat this entity as new by converting its key toString and saving it in diff object. When diff object is used for centre restoration,
                //     this string will be passed back to findByKeyAndFetch method and, again, the entity will be created ad-hoc (convertFrom method).
                try {
                    final String entString = ent.toString();
                    if (!ent.isIdOnlyProxy() && !KEY_NOT_ASSIGNED.equals(entString)) {
                        return entString;
                    }
                } catch (final Exception ex) {
                    logger.warn("Ad-hoc created entity with empty ID, that is used in crit-only single criterion, can not be converted to string. UNKNOWN 'not found mock' will be used.", ex);
                }
                return createNotFoundMockString("UNKNOWN");
            }
            return ID_PREFIX + ent.getId().toString();
        } else {
            return ent.getKey().toString();
        }
    }, entity);
    /// Function to get title of surrogate configuration from surrogate name and save-as name.
    ///
    public static final Function<String, Function<Optional<String>, String>> NAME_OF =
        surrogateName -> saveAs -> saveAsSpecific(surrogateName, saveAs) + DIFFERENCES_SUFFIX;
    
    /** Protected default constructor to prevent instantiation. */
    protected CentreUpdater() {
    }
    
    private static String saveAsSpecific(final String name, final Optional<String> saveAsName) {
        return saveAsName.map(san -> format("%s[%s]", name, san)).orElse(name);
    }
    
    /// Returns the current version of centre.
    /// The centre is initialised if it is not created yet, and updated if it is stale.
    ///
    /// Initialisation / updating goes through the following chain: 'default centre' + 'differences centre' := 'centre'.
    ///
    /// Centre on its own is never saved, but it is used to create 'differences' (when committing is performed).
    ///
    /// @param name  surrogate name of the centre (fresh or saved);
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    ///
    public static ICentreDomainTreeManagerAndEnhancer updateCentre(
            final User user,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final String name,
            final Optional<String> saveAsName,
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder) {
        final var saveAsSpecificName = saveAsSpecific(name, saveAsName);
        final var updatedDiff = updateDifferences(miType, user, saveAsSpecificName, name, saveAsName, webUiConfig, companionFinder);
        return loadCentreFromDefaultAndDiff(miType, updatedDiff, webUiConfig, companionFinder);
    }

    /// Returns the FRESH centre of `user` for the configuration with `saveAsName`, if it exists.
    /// Otherwise, returns the default centre.
    /// Unlike [#updateCentre(User, Class, String, Optional, IWebUiConfig, ICompanionObjectFinder)], nothing is saved.
    ///
    /// It is used for centre contexts that may come from a tiny hyperlink created by another user.
    /// Saving would add a configuration with the title used by that user to the configurations of `user`.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    ///
    public static ICentreDomainTreeManagerAndEnhancer findFreshCentreOrDefault(
            final User user,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Optional<String> saveAsName,
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder) {
        return retrieveDiff(miType, user, NAME_OF.apply(FRESH_CENTRE_NAME).apply(saveAsName), companionFinder)
            .map(freshDiff -> loadCentreFromDefaultAndDiff(miType, freshDiff, webUiConfig, companionFinder))
            .orElseGet(() -> getDefaultCentre(miType, webUiConfig));
    }
    
    /// Creates the diff string of a PREVIOUSLY_RUN centre, which the client keeps.
    ///
    /// The diff string is the diff of `previouslyRunCentre` against the default centre, serialised to JSON.
    /// It is the same JSON that is persisted as the body of a surrogate centre, but as a [String] instead of bytes.
    /// The client keeps the diff string as is, without reading it, and sends it back.
    /// The centre is then restored with [#restorePreviouslyRunCentre(String, Class, IWebUiConfig, ICompanionObjectFinder)].
    ///
    public static String createPreviouslyRunDiffString(
        final ICentreDomainTreeManagerAndEnhancer previouslyRunCentre,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig
    ) {
        return createPreviouslyRunDiffString(previouslyRunCentre, getDefaultCentre(miType, webUiConfig), getEntityType(miType));
    }
    
    /// Creates the diff string of a PREVIOUSLY_RUN centre against `defaultCentre` of `root` type.
    ///
    static String createPreviouslyRunDiffString(
        final ICentreDomainTreeManagerAndEnhancer previouslyRunCentre,
        final ICentreDomainTreeManagerAndEnhancer defaultCentre,
        final Class<AbstractEntity<?>> root
    ) {
        final var previouslyRunDiff = createDifferences(previouslyRunCentre, defaultCentre, root);
        final var previouslyRunDiffBytes = CENTRE_DIFF_SERIALISER.serialise(previouslyRunDiff);
        return new String(previouslyRunDiffBytes, UTF_8);
    }
    
    /// Restores a PREVIOUSLY_RUN centre from the diff string that the client keeps.
    /// The diff string is created by [#createPreviouslyRunDiffString(ICentreDomainTreeManagerAndEnhancer, Class, IWebUiConfig)].
    ///
    /// The centre is the default centre with the diff applied, in the same way as a persisted surrogate centre is loaded.
    /// Fails with [#ERR_PREVIOUSLY_RUN_NOT_AVAILABLE] if the diff string is missing or is not a centre diff.
    /// It also fails with it if values in the diff have a wrong type or shape.
    ///
    /// The diff string may have been changed in the client, so it may name any entity as the value of a crit-only single criterion.
    /// Such values are looked up with the data filter of the current user, and an entity hidden by it leaves the criterion without a value.
    /// The `lastSeen` of a dynamic column is kept between the epoch and the current time, see `applyDifferences`.
    ///
    public static ICentreDomainTreeManagerAndEnhancer restorePreviouslyRunCentre(
        final String previouslyRunDiffString,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        final var previouslyRunDiff = deserialisePreviouslyRunDiff(previouslyRunDiffString);
        return applyPreviouslyRunDiff(getDefaultCentre(miType, webUiConfig), previouslyRunDiff, getEntityType(miType), companionFinder);
    }
    
    /// Restores a PREVIOUSLY_RUN centre from the diff string that the client keeps.
    /// The diff is applied to `defaultCentre` of `root` type.
    ///
    static ICentreDomainTreeManagerAndEnhancer restorePreviouslyRunCentre(
        final String previouslyRunDiffString,
        final ICentreDomainTreeManagerAndEnhancer defaultCentre,
        final Class<AbstractEntity<?>> root,
        final ICompanionObjectFinder companionFinder
    ) {
        final var previouslyRunDiff = deserialisePreviouslyRunDiff(previouslyRunDiffString);
        return applyPreviouslyRunDiff(defaultCentre, previouslyRunDiff, root, companionFinder);
    }

    /// Applies the diff of a PREVIOUSLY_RUN centre, which the client keeps, to `defaultCentre` of `root` type.
    ///
    /// The client may change the diff string, so values in the diff may have a wrong type or shape.
    /// Applying such values fails with [#ERR_PREVIOUSLY_RUN_NOT_AVAILABLE], as does a diff string that is not a centre diff.
    /// Only the exceptions that such values cause are turned into this failure, and other exceptions are thrown as they are.
    /// A criterion value that cannot be converted, e.g., an entity that cannot be looked up, leaves the criterion without a value, as when FRESH and SAVED centres are loaded.
    ///
    private static ICentreDomainTreeManagerAndEnhancer applyPreviouslyRunDiff(
        final ICentreDomainTreeManagerAndEnhancer defaultCentre,
        final Map<String, Object> previouslyRunDiff,
        final Class<AbstractEntity<?>> root,
        final ICompanionObjectFinder companionFinder
    ) {
        try {
            return applyDifferences(defaultCentre, previouslyRunDiff, root, companionFinder);
        } catch (final ClassCastException | NullPointerException | NoSuchElementException | IllegalArgumentException ex) {
            logger.warn("The diff string of the PREVIOUSLY_RUN centre sent by the client has values of a wrong type or shape.", ex);
            throw failure(ERR_PREVIOUSLY_RUN_NOT_AVAILABLE);
        }
    }
    
    /// Deserialises the diff of a PREVIOUSLY_RUN centre from the diff string that the client keeps.
    /// Fails with [#ERR_PREVIOUSLY_RUN_NOT_AVAILABLE] if the diff string is missing or is not a centre diff.
    ///
    private static Map<String, Object> deserialisePreviouslyRunDiff(final String previouslyRunDiffString) {
        if (isEmpty(previouslyRunDiffString)) {
            logger.warn("The client has not sent the diff string of its PREVIOUSLY_RUN centre.");
            throw failure(ERR_PREVIOUSLY_RUN_NOT_AVAILABLE);
        }
        try {
            final var previouslyRunDiffBytes = previouslyRunDiffString.getBytes(UTF_8);
            final var previouslyRunDiff = CENTRE_DIFF_SERIALISER.deserialise(previouslyRunDiffBytes);
            if (previouslyRunDiff == null || !(previouslyRunDiff.get(PROPERTIES) instanceof Map)) {
                logger.warn("The diff string of the PREVIOUSLY_RUN centre sent by the client is not a centre diff.");
                throw failure(ERR_PREVIOUSLY_RUN_NOT_AVAILABLE);
            }
            return previouslyRunDiff;
        } catch (final SerialisationException ex) {
            logger.warn("The diff string of the PREVIOUSLY_RUN centre sent by the client could not be deserialised.", ex);
            throw failure(ERR_PREVIOUSLY_RUN_NOT_AVAILABLE);
        }
    }
    
    /// Updates (retrieves) current version of centre description.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    ///
    public static String updateCentreDesc(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder
    ) {
        final var saveAsSpecificName = saveAsSpecific(FRESH_CENTRE_NAME, saveAsName);
        final var eccWithDesc = findConfig(miType, user, saveAsSpecificName + DIFFERENCES_SUFFIX, companionFinder);
        return eccWithDesc == null ? null : eccWithDesc.getDesc();
    }
    
    /// Updates (retrieves) current version of centre dashboardable indicator.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    ///
    public static boolean updateCentreDashboardable(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder
    ) {
        final var saveAsSpecificName = saveAsSpecific(FRESH_CENTRE_NAME, saveAsName);
        final var config = findConfig(miType, user, saveAsSpecificName + DIFFERENCES_SUFFIX, companionFinder);
        return config != null && config.isDashboardable();
    }
    
    /// Updates (retrieves) current version of centre runAutomatically.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    /// @param webUiConfig  only specify where FRESH configuration may not exist, to take the Centre DSL default
    /// @param selectionCrit  only specify where the configuration may be inherited, otherwise that is not checked
    ///
    public static boolean updateCentreRunAutomatically(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder,
        final IWebUiConfig webUiConfig,
        final EnhancedCentreEntityQueryCriteria<?, ?> selectionCrit
    ) {
        if (isLink(saveAsName)) { // link
            return true;
        }
        final Function<User, Function<Optional<String>, Boolean>> calcRunAutomaticallyFor = customUser -> customSaveAsName -> {
            final var saveAsSpecificName = saveAsSpecific(FRESH_CENTRE_NAME, customSaveAsName);
            final var config = findConfig(miType, customUser, saveAsSpecificName + DIFFERENCES_SUFFIX, companionFinder);
            return config != null ? config.isRunAutomatically() : webUiConfig != null ? defaultRunAutomatically(miType, webUiConfig) : false;
        };
        if (!saveAsName.isPresent()) {
            return calcRunAutomaticallyFor.apply(user).apply(saveAsName); // default
        }
        if (!user.isBase() && selectionCrit != null) {
            final Optional<LoadableCentreConfig> loadableConfigOpt = findLoadableConfig(saveAsName, selectionCrit);
            if (loadableConfigOpt.isPresent() && loadableConfigOpt.get().isInherited()) {
                if (loadableConfigOpt.get().isBase()) { // inherited from base
                    return calcRunAutomaticallyFor.apply(user.getBasedOnUser()).apply(saveAsName);
                } else { // inherited from shared
                    return calcRunAutomaticallyFor.apply(loadableConfigOpt.get().getSharedBy()).apply(of(loadableConfigOpt.get().getSaveAsName()));
                }
            }
        }
        return calcRunAutomaticallyFor.apply(user).apply(saveAsName); // own save-as (including orphaned)
    }

    /// Updates (retrieves) current version of centre dashboard refresh frequency.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    ///
    public static DashboardRefreshFrequency updateCentreDashboardRefreshFrequency(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder
    ) {
        final var saveAsSpecificName = saveAsSpecific(FRESH_CENTRE_NAME, saveAsName);
        final var config = findConfig(miType, user, saveAsSpecificName + DIFFERENCES_SUFFIX, companionFinder);
        return config != null ? config.getDashboardRefreshFrequency() : null;
    }
    
    /// Updates (retrieves) current version of centre uuid.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    ///
    public static Optional<String> updateCentreConfigUuid(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder
    ) {
        return saveAsName.map(name -> {
            final var saveAsSpecificName = saveAsSpecific(FRESH_CENTRE_NAME, of(name));
            final var eccWithDesc = findConfig(miType, user, saveAsSpecificName + DIFFERENCES_SUFFIX, companionFinder);
            return eccWithDesc == null ? null : eccWithDesc.getConfigUuid();
        });
    }
    
    /// Changes configuration title to `newTitle` and description to `newDesc`.
    /// These changes are saved to persistent storage.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    /// @param newTitle  new title for configuration (aka 'saveAsName')
    /// @param newDashboardable  whether edited centre configuration should be present on a dashboard
    /// @param newDashboardRefreshFrequency  refresh frequency for edited centre configuration on a dashboard
    /// @param newDesc  new description for configuration
    ///
    public static void editCentreTitleAndDesc(
            final User user,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Optional<String> saveAsName,
            final String newTitle,
            final String newDesc,
            final boolean newDashboardable,
            final DashboardRefreshFrequency newDashboardRefreshFrequency,
            final ICompanionObjectFinder companionFinder) {
        final var currentNameFresh = NAME_OF.apply(FRESH_CENTRE_NAME).apply(saveAsName);
        final var currentNameSaved = NAME_OF.apply(SAVED_CENTRE_NAME).apply(saveAsName);
        final EntityCentreConfig freshConfig = findConfig(miType, user, currentNameFresh, companionFinder);
        final EntityCentreConfig savedConfig = findConfig(miType, user, currentNameSaved, companionFinder);
        if (freshConfig == null || savedConfig == null) {
            throw failuref("Fresh or saved configuration for configuration [%s] does not exist.", saveAsName);
        }
        
        // newTitle
        final var newSaveAsName = of(newTitle);
        freshConfig.setTitle(NAME_OF.apply(FRESH_CENTRE_NAME).apply(newSaveAsName));
        savedConfig.setTitle(NAME_OF.apply(SAVED_CENTRE_NAME).apply(newSaveAsName));
        // newDesc / newDashboardable / newDashboardRefreshFrequency
        freshConfig.setDesc(newDesc);
        freshConfig.setDashboardable(newDashboardable);
        freshConfig.setDashboardRefreshFrequency(newDashboardRefreshFrequency);
        
        // clear all centres with the same name in the case where title has been changed -- new title potentially can be in conflict with another configuration and that another configuration should be deleted
        if (!equalsEx(saveAsName, of(newTitle))) {
            CentreUpdaterUtils.removeCentres(user, miType, companionFinder, freshConfig.getTitle(), savedConfig.getTitle());
        }

        final EntityCentreConfigCo co$EntityCentreConfig = companionFinder.find(EntityCentreConfig.class);
        // save
        co$EntityCentreConfig.saveWithRetry(freshConfig); // editCentreTitleAndDesc is not used inside other transaction scopes (i.e. CentreConfigEditActionDao.performSave and AbstractCentreConfigCommitActionDao.save do not have @SessionRequired) -- saveWithRetry can be used
        co$EntityCentreConfig.saveWithRetry(savedConfig);
    }
    
    /// Changes configuration's runAutomatically and saves these changes to persistent storage.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    /// @param newRunAutomatically  new runAutomatically for configuration
    ///
    public static void configureCentre(
            final User user,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Optional<String> saveAsName,
            final boolean newRunAutomatically,
            final ICompanionObjectFinder companionFinder) {
        final var saveAsSpecificName = saveAsSpecific(FRESH_CENTRE_NAME, saveAsName);
        final var freshConfig = findConfig(miType, user, saveAsSpecificName + DIFFERENCES_SUFFIX , companionFinder);
        if (freshConfig != null) {
            freshConfig.setRunAutomatically(newRunAutomatically);
            final EntityCentreConfigCo co$EntityCentreConfig = companionFinder.find(EntityCentreConfig.class);
            co$EntityCentreConfig.saveWithRetry(freshConfig); // configureCentre is not used inside other transaction scopes (i.e. CentreConfigConfigureActionDao.save has no @SessionRequired) -- saveWithRetry can be used
        }
    }
    
    /// Removes centres from persistent storage (diffs) by their `names`.
    ///
    /// Please be careful when removing centres for the purpose of later update.
    /// Preferred state and custom description need to be maintained properly.
    ///
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    /// @param names  surrogate names of the centres (fresh or saved).
    ///
    public static void removeCentres(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder,
        final String ... names
    ) {
        // remove corresponding diff centre instances from persistent storage
        final var saveAsSpecificDiffNames = stream(names).map(name -> saveAsSpecific(name, saveAsName) + DIFFERENCES_SUFFIX).toArray(String[]::new);
        CentreUpdaterUtils.removeCentres(user, miType, companionFinder, saveAsSpecificDiffNames);
    }
    
    /// Initialises and commits centre from the passed `centreToBeInitialisedAndCommitted` instance.
    /// The centre is committed for the surrogate centre with concrete `name`.
    ///
    /// Please note that this operation is immutable in regard to the surrogate centre instance being copied.
    ///
    /// IMPORTANT WARNING: avoids centre config self-conflict checks.
    /// ONLY TO BE USED NOT IN ANOTHER SessionRequired TRANSACTION SCOPE.
    ///
    /// @param name  surrogate name of the centre (fresh or saved).
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    /// @param centre  the centre manager to commit
    /// @param newDesc  new description to be saved into persistent storage
    ///
    public static ICentreDomainTreeManagerAndEnhancer commitCentreWithoutConflicts(
            final User user,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final String name,
            final Optional<String> saveAsName,
            final ICentreDomainTreeManagerAndEnhancer centre,
            final String newDesc,
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder) {
        final var saveAsSpecificName = saveAsSpecific(name, saveAsName);
        final ICentreDomainTreeManagerAndEnhancer defaultCentre = getDefaultCentre(miType, webUiConfig);
        // override old 'diff' with recently created one and save it
        saveEntityCentreManager(
            createDifferences(centre, defaultCentre, getEntityType(miType)),
            miType,
            user,
            saveAsSpecificName + DIFFERENCES_SUFFIX,
            newDesc,
            companionFinder,
            identity()
        );
        return centre;
    }
    
    /// Commits centre from the passed `diff` object for surrogate centre with concrete `name`.
    /// Constructs [ICentreDomainTreeManagerAndEnhancer] from that `diff`.
    ///
    /// IMPORTANT WARNING: avoids centre config self-conflict checks.
    /// ONLY TO BE USED NOT IN ANOTHER SessionRequired TRANSACTION SCOPE.
    ///
    /// @param name  surrogate name of the centre (fresh or saved).
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    /// @param defaultCentre  centre instance to be used for constructing desired centre manager from `diff` object
    /// @param diff  differences object being committed (diffs comparing to default centre)
    /// @param newDesc  new description to be saved into persistent storage
    /// @param adjustConfig  function to adjust centre configuration ([EntityCentreConfig]) before save
    ///
    public static ICentreDomainTreeManagerAndEnhancer commitCentreDiffWithoutConflicts(
            final User user,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final String name,
            final Optional<String> saveAsName,
            final ICentreDomainTreeManagerAndEnhancer defaultCentre,
            final Map<String, Object> diff,
            final String newDesc,
            final ICompanionObjectFinder companionFinder,
            final Function<EntityCentreConfig, EntityCentreConfig> adjustConfig) {
        final var saveAsSpecificName = saveAsSpecific(name, saveAsName);
        // override old 'diff' with recently created one and save it
        saveEntityCentreManager(diff, miType, user, saveAsSpecificName + DIFFERENCES_SUFFIX, newDesc, companionFinder, adjustConfig);
        return applyDifferences(defaultCentre, diff, getEntityType(miType), companionFinder);
    }
    
    /// Finds loadable configurations for current user and specified `miType`.
    /// [LoadableCentreConfig] instances are sorted by title.
    /// Inherited configurations receive appropriate [LoadableCentreConfig#isInherited()] flag.
    /// Inherited from shared configurations receive appropriate [LoadableCentreConfig#getSharedBy()] user.
    ///
    /// Please note that inheritance from base is purely defined by 'saveAsName'.
    /// Configurations of a user and of its base user with the same 'saveAsName' are in inheritance relationship.
    ///
    public static Function<Optional<Optional<String>>, List<LoadableCentreConfig>> loadableConfigurations(
            final User user,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final ICompanionObjectFinder companionFinder,
            final ICentreConfigSharingModel sharingModel) {
        return saveAsNameOpt -> {
            final List<LoadableCentreConfig> loadableConfigurations = new ArrayList<>();
            
            final EntityCentreConfigCo eccCompanion = companionFinder.find(EntityCentreConfig.class);
            final LoadableCentreConfigCo lccCompanion = companionFinder.find(LoadableCentreConfig.class);
            
            final var queryForCurrentUser = findConfigsFunction(user, miType).apply(saveAsNameOpt);
            final fetch<EntityCentreConfig> fetch = FETCH_CONFIG.with("configUuid");
            if (user.isBase()) {
                try (final Stream<EntityCentreConfig> stream = eccCompanion.stream(from(queryForCurrentUser).with(fetch).model()) ) {
                    stream.forEach(ecc -> {
                        loadableConfigurations.add(createLoadableCentreConfig(ecc, false, FRESH_CENTRE_NAME, lccCompanion));
                    });
                    loadableConfigurations.remove(new LoadableCentreConfig().setKey(LINK_CONFIG_TITLE)); // exclude 'link' configuration from load dialog if it is present (aka centre 'link' with criteria parameters was loaded at least once)
                }
            } else {
                final var queryForBaseUser = findConfigsFunction(
                    user.getBasedOnUser(),
                    miType
                ).apply(saveAsNameOpt);
                try (final Stream<EntityCentreConfig> streamForCurrentUser = eccCompanion.stream(from(queryForCurrentUser).with(fetch).model());
                     final Stream<EntityCentreConfig> streamForBaseUser = eccCompanion.stream(from(queryForBaseUser).with(fetch).model())) {
                    streamForCurrentUser.forEach(ecc -> {
                        loadableConfigurations.add(createLoadableCentreConfig(ecc, false, FRESH_CENTRE_NAME, lccCompanion));
                    });
                    streamForBaseUser.forEach(ecc -> {
                        final var lcc = createLoadableCentreConfig(ecc, true, FRESH_CENTRE_NAME, lccCompanion);
                        if (loadableConfigurations.contains(lcc)) {
                            final LoadableCentreConfig foundLcc = loadableConfigurations.stream().filter(item -> item.equals(lcc)).findAny().get();
                            foundLcc.setInherited(true); // description of specific config has a priority over base config
                        } else {
                            loadableConfigurations.add(lcc);
                        }
                    });
                    loadableConfigurations.remove(new LoadableCentreConfig().setKey(LINK_CONFIG_TITLE)); // exclude 'link' configuration from load dialog if it is present (aka centre 'link' with criteria parameters was loaded at least once)
                    // collect uuids for not inherited from base configurations, aka own save-as configs or inherited from shared
                    final Set<String> notInheritedFromBaseUuids = loadableConfigurations.stream()
                        .filter(lcc -> lcc != null && !lcc.isInherited() && lcc.getConfig() != null)
                        .map(lcc -> lcc.getConfig().getConfigUuid())
                        .collect(toSet());
                    
                    // find config creators not being equal to current user...
                    if (!notInheritedFromBaseUuids.isEmpty()) {
                        eccCompanion.getAllEntities(
                            from(centreConfigQueryFor(miType, SAVED_CENTRE_NAME)
                                .and().prop("configUuid").in().values(notInheritedFromBaseUuids.toArray())
                                .and().prop("owner").ne().val(user)
                                .and().begin() // we look only for shared configs; base user could have changed the title of base config already loaded by current user; so we need to look for ...
                                    .prop("owner.base").eq().val(false) // ... owners that are not base users ...
                                    .or().prop("owner").ne().val(user.getBasedOnUser()) // ... or base users but not base for current user
                                .end().model()
                            )
                            .with(FETCH_CONFIG.with("configUuid").with("owner", fetch(User.class).with("key")))
                            .lightweight().model()
                        ).stream()
                        .forEach(ecc -> {
                            if (sharingModel.isSharedWith(ecc.getConfigUuid(), user).isSuccessful()) {
                                final LoadableCentreConfig foundLcc = loadableConfigurations.stream().filter(lcc -> lcc.getConfig() != null && ecc.getConfigUuid().equals(lcc.getConfig().getConfigUuid())).findAny().get();
                                foundLcc.setInherited(true); // ... and make corresponding configuration inherited (from shared) ...
                                foundLcc.setSharedByMessage(sharingModel.sharedByMessage(ecc.getOwner())); // ... with appropriate domain-specific message indication about that
                                foundLcc.setSharedBy(ecc.getOwner());
                                foundLcc.setSaveAsName(obtainTitleFrom(ecc.getTitle(), SAVED_CENTRE_NAME));
                            }
                        });
                    }
                    
                    // Mark own save-as configurations as orphaned for those being disconnected from base / shared (not created by current 'user'):
                    
                    // function for getting own save-as LoadableCentreConfigs
                    final Supplier<Stream<LoadableCentreConfig>> ownLoadableConfigurationsSupplier = () -> loadableConfigurations.stream()
                        .filter(lcc -> !lcc.isInherited()); // all non-inherited configurations, that were left after shared / base processing, are considered own save-as
                    
                    // collect uuids for own save-as configurations
                    final Set<String> ownSaveAsUuids = ownLoadableConfigurationsSupplier.get()
                        .filter(lcc -> lcc != null && lcc.getConfig() != null)
                        .map(lcc -> lcc.getConfig().getConfigUuid()) // all loadable configs always have configUuids present
                        .collect(toSet());
                    
                    if (!ownSaveAsUuids.isEmpty()) {
                        // find config creators for that uuids
                        final var savedConfigsWithCreators = eccCompanion.getAllEntities(
                            from(centreConfigQueryFor(miType, SAVED_CENTRE_NAME)
                                .and().prop("configUuid").in().values(ownSaveAsUuids.toArray()).model()
                            )
                            .with(FETCH_CONFIG.with("configUuid").with("owner", fetch(User.class).with("key")))
                            .lightweight().model()
                        );
                        
                        // iterate through own loadable configurations and ...
                        ownLoadableConfigurationsSupplier.get().forEach(lcc -> {
                            final Optional<EntityCentreConfig> creatorConfigOpt = savedConfigsWithCreators.stream()
                                .filter(savedConfig -> lcc.getConfig() != null && savedConfig.getConfigUuid().equals(lcc.getConfig().getConfigUuid())) // savedConfig.getConfigUuid() always present, also lcc.getConfig() / lcc.getConfig().getConfigUuid() are always present too
                                .findAny();
                            if (!creatorConfigOpt.isPresent()) { // ... mark orphaned due to upstream config deleted (either base or shared)
                                lcc.setOrphanedSharingMessage(UPSTREAM_CONFIG_DISCONNECTED_MESSAGE);
                            } else {
                                final User creator = creatorConfigOpt.get().getOwner();
                                if (!areEqual(user, creator)) { // (consider only not own save-as)
                                    lcc.setOrphanedSharingMessage(UPSTREAM_CONFIG_DISCONNECTED_MESSAGE); // ... mark as orphaned from shared / based configuration
                                }
                            }
                        });
                    }
                    
                }
            }
            Collections.sort(loadableConfigurations);
            return loadableConfigurations;
        };
    }

    /**
     * Creates function for loading of FRESH configs -- either all or one based on function argument.
     */
    private static Function<Optional<Optional<String>>, EntityResultQueryModel<EntityCentreConfig>> findConfigsFunction(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType
    ) {
        return saveAsNameOpt -> {
            return saveAsNameOpt
                .map(saveAsName -> modelFor(user, miType.getName(), NAME_OF.apply(FRESH_CENTRE_NAME).apply(saveAsName)))
                .orElseGet(() -> centreConfigQueryFor(user, miType, FRESH_CENTRE_NAME).model());
        };
    }
    
    /// Returns the [EntityCentreConfig] property that marks a configuration as preferred on the specified `device`.
    ///
    /// Configurations of all devices share one namespace, but preferredness is kept per device profile.
    /// A configuration made preferred on a phone therefore does not change what opens on a desktop, and vice versa.
    ///
    private static String preferredPropFor(final DeviceProfile device) {
        return switch (requireNonNull(device, "The device profile of the request being served is unknown.")) {
            case DESKTOP -> "preferred";
            case MOBILE -> "preferredOnMobile";
        };
    }

    /// Marks `ecc` as preferred or not preferred on the specified `device`.
    /// Its preferredness on the other device profile is left intact.
    ///
    private static EntityCentreConfig setPreferred(final EntityCentreConfig ecc, final DeviceProfile device, final boolean value) {
        ecc.set(preferredPropFor(device), value);
        return ecc;
    }

    /// Returns the device profiles on which the `saveAsName`d configuration of `user` is preferred.
    ///
    /// The preferred flags of all device profiles are kept on the FRESH centre of a configuration.
    /// [#renewInheritedFromBase] deletes and recreates that centre.
    /// It uses this to restore the flags afterwards.
    /// A default configuration is never preferred explicitly, so no profile is returned for it.
    ///
    private static Set<DeviceProfile> preferredDeviceProfiles(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder
    ) {
        return saveAsName
            .flatMap(name -> findConfigOpt(
                miType,
                user,
                NAME_OF.apply(FRESH_CENTRE_NAME).apply(saveAsName),
                companionFinder,
                fetchWithKeyAndDesc(EntityCentreConfig.class).with("preferred").with("preferredOnMobile").fetchModel()
            ))
            .map(config -> stream(DeviceProfile.values())
                .filter(device -> config.<Boolean>get(preferredPropFor(device)))
                .collect(toSet())
            )
            .orElseGet(Set::of);
    }

    /**
     * Returns {@link List} of preferred {@link EntityCentreConfig} configurations for specified {@code user}, {@code device} and concrete
     * {@code miType}'ed menu item.
     * <p>
     * Please note that by design this list should return single or none instance.
     * 
     * @param user
     * @param miType
     * @param device
     * @return
     */
    private static List<EntityCentreConfig> getAllPreferredConfigs(final User user, final Class<? extends MiWithConfigurationSupport<?>> miType, final DeviceProfile device, final ICompanionObjectFinder companionFinder) {
        final EntityCentreConfigCo eccCompanion = companionFinder.find(EntityCentreConfig.class);
        final var queryForCurrentUser = centreConfigQueryFor(user, miType, FRESH_CENTRE_NAME)
            .and().prop(preferredPropFor(device)).eq().val(true).model();
        final var fetch = fetchWithKeyAndDesc(EntityCentreConfig.class).with(preferredPropFor(device)).fetchModel();
        return eccCompanion.getAllEntities(from(queryForCurrentUser).with(fetch).model());
    }
    
    /// Determines the preferred configuration `saveAsName` of `user` for concrete `miType`'ed menu item.
    ///
    /// Preferredness is kept per device profile.
    /// The device profile of the request being served is used, see [IWebUiConfig#currentDeviceProfile()].
    ///
    public static Optional<String> retrievePreferredConfigName(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final ICompanionObjectFinder companionFinder,
        final IWebUiConfig webUiConfig
    ) {
        if (webUiConfig.isEmbeddedCentreAndNotAllowCustomised(miType)) {
            return empty();
        }
        final var prefConfigs = getAllPreferredConfigs(user, miType, webUiConfig.currentDeviceProfile(), companionFinder);
        return prefConfigs.stream().findAny().map(ecc -> obtainTitleFrom(ecc.getTitle(), FRESH_CENTRE_NAME));
    }
    
    /// Makes `saveAsName`d configuration preferred for `user` and concrete `miType`'ed menu item.
    ///
    /// Preferredness is kept per device profile.
    /// Only the one of the request being served is affected, see [IWebUiConfig#currentDeviceProfile()].
    /// Does nothing for embedded centres, so default configurations are always preferred for them.
    ///
    public static void makePreferred(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder,
        final IWebUiConfig webUiConfig
    ) {
        makePreferredOn(user, miType, saveAsName, webUiConfig.currentDeviceProfile(), companionFinder, webUiConfig);
    }

    /// Renews the surrogate centres of the `saveAsName`d configuration of `user`, inherited from base.
    ///
    /// They are deleted, and then recreated from the SAVED centre of the base configuration by [#updateCentre].
    /// SAVED is always renewed.
    /// FRESH is renewed too, unless `keepUnsavedChanges` is set and FRESH differs from SAVED.
    /// Load and opening by uuid keep unsaved changes, so that Discard loads the changes of the base user later.
    /// Discard itself does not.
    ///
    /// Deleting FRESH also deletes the preferred flags kept on it.
    /// They are therefore recorded beforehand, and restored on every device profile they were set for.
    /// Returns the FRESH centre after renewal.
    ///
    public static ICentreDomainTreeManagerAndEnhancer renewInheritedFromBase(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final boolean keepUnsavedChanges,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        final var preferredProfiles = preferredDeviceProfiles(user, miType, saveAsName, companionFinder);
        final var hasUnsavedChanges = keepUnsavedChanges && isFreshCentreChanged(
            updateCentre(user, miType, FRESH_CENTRE_NAME, saveAsName, webUiConfig, companionFinder),
            updateCentre(user, miType, SAVED_CENTRE_NAME, saveAsName, webUiConfig, companionFinder)
        );
        if (hasUnsavedChanges) {
            removeCentres(user, miType, saveAsName, companionFinder, SAVED_CENTRE_NAME);
        } else {
            removeCentres(user, miType, saveAsName, companionFinder, FRESH_CENTRE_NAME, SAVED_CENTRE_NAME);
        }
        final var freshCentre = updateCentre(user, miType, FRESH_CENTRE_NAME, saveAsName, webUiConfig, companionFinder);
        // Do not leave only FRESH centre out of two (FRESH + SAVED) => update SAVED centre explicitly.
        updateCentre(user, miType, SAVED_CENTRE_NAME, saveAsName, webUiConfig, companionFinder);
        restorePreferred(user, miType, saveAsName, preferredProfiles, companionFinder, webUiConfig);
        return freshCentre;
    }

    /// Makes `saveAsName`d configuration preferred again on each of `deviceProfiles`, unless it already is.
    ///
    /// Deleting and recreating the FRESH centre of a configuration loses its preferred flags.
    /// [#renewInheritedFromBase] records them beforehand.
    /// This method restores them afterwards.
    ///
    private static void restorePreferred(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final Set<DeviceProfile> deviceProfiles,
        final ICompanionObjectFinder companionFinder,
        final IWebUiConfig webUiConfig
    ) {
        final var alreadyPreferredOn = preferredDeviceProfiles(user, miType, saveAsName, companionFinder);
        deviceProfiles.stream()
            .filter(device -> !alreadyPreferredOn.contains(device))
            .forEach(device -> makePreferredOn(user, miType, saveAsName, device, companionFinder, webUiConfig));
    }

    /// Makes `saveAsName`d configuration preferred for `user` and concrete `miType`'ed menu item on `device`.
    ///
    /// The preferredness of the other device profile is left intact.
    /// Does nothing for embedded centres, so default configurations are always preferred for them.
    ///
    private static void makePreferredOn(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final Optional<String> saveAsName,
        final DeviceProfile device,
        final ICompanionObjectFinder companionFinder,
        final IWebUiConfig webUiConfig
    ) {
        if (!webUiConfig.isEmbeddedCentreAndNotAllowCustomised(miType)) { // standalone centres only, not embedded
            final EntityCentreConfigCo eccCompanion = companionFinder.find(EntityCentreConfig.class);
            final List<EntityCentreConfig> prefConfigs = getAllPreferredConfigs(user, miType, device, companionFinder);
            prefConfigs.stream().forEach(ecc -> eccCompanion.saveWithRetry(setPreferred(ecc, device, false)));
            if (saveAsName.isPresent()) {
                findConfigOpt(
                    miType,
                    user,
                    saveAsSpecific(FRESH_CENTRE_NAME, saveAsName) + DIFFERENCES_SUFFIX,
                    companionFinder,
                    // Only the preferred flag is changed, and only changed properties are saved.
                    fetchWithKeyAndDesc(EntityCentreConfig.class, true).with(preferredPropFor(device)).fetchModel()
                ).ifPresent(ecc ->
                    eccCompanion.saveWithRetry( // not used inside other transaction scopes (e.g. CentreConfigLoadActionDao->makePreferredConfig->makePreferred does not have @SessionRequired) -- saveWithRetry can be used
                        setPreferred(ecc, device, true)
                    )
                );
            }
        }
    }
    
    /**
     * Creates {@link LoadableCentreConfig} instance from <code>ecc</code>'s title and description.
     * 
     * @param ecc -- centre config entity with 'title', 'desc' and 'configUuid' fetched
     * @param inherited -- indicates whether {@link LoadableCentreConfig} instance being created needs to be 'inherited'
     * @param surrogateNamePrefix
     * @param lccCompanion
     * @return
     */
    private static LoadableCentreConfig createLoadableCentreConfig(final EntityCentreConfig ecc, final boolean inherited, final String surrogateNamePrefix, final LoadableCentreConfigCo lccCompanion) {
        final LoadableCentreConfig lcc = lccCompanion.new_();
        lcc.setInherited(inherited).setConfig(ecc).setKey(obtainTitleFrom(ecc.getTitle(), surrogateNamePrefix)).setDesc(ecc.getDesc());
        return lcc;
    }
    
    /**
     * Receives actual title from surrogate name persisted inside {@link EntityCentreConfig#getTitle()}.
     * 
     * @param title
     * @param surrogateNamePrefix
     * @return
     */
    public static String obtainTitleFrom(final String title, final String surrogateNamePrefix) {
        final String surrogateWithSuffix = title.replaceFirst(surrogateNamePrefix, "");
        return surrogateWithSuffix.substring(1, surrogateWithSuffix.lastIndexOf("]"));
    }
    
    /// Creates a function that returns a query to find centre configurations persisted.
    ///
    /// Looks only for named / link configurations, default configurations are avoided.
    ///
    /// @param miType  menu item type to which the centre configurations belong
    /// @param surrogateName  surrogate name of the centre, fresh or saved
    ///
    static ICompoundCondition0<EntityCentreConfig> centreConfigQueryFor(
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final String surrogateName
    ) {
        return select(EntityCentreConfig.class).where()
            .prop("title").like().val(surrogateName + "[%")
            .and().prop("menuItem.key").eq().val(miType.getName());
    }
    
    /// Creates a function that returns a query to find centre configurations persisted for `user`.
    ///
    /// Looks only for named / link configurations, default configurations are avoided.
    ///
    /// @param surrogateName  surrogate name of the centre (fresh or saved)
    ///
    static ICompoundCondition0<EntityCentreConfig> centreConfigQueryFor(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final String surrogateName
    ) {
        return centreConfigQueryFor(miType, surrogateName)
            .and().prop("owner").eq().val(user);
    }
    
    /**
     * Loads centre through the following chain: 'default centre' + 'differences' := 'centre'.
     *
     * @param user
     * @param miType
     * @param saveAsName -- user-defined title of 'saveAs' centre configuration or empty {@link Optional} for unnamed centre
     * @param updatedDiff -- updated differences
     * @param companionFinder
     *
     * @return
     */
    private static ICentreDomainTreeManagerAndEnhancer loadCentreFromDefaultAndDiff(
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Map<String, Object> updatedDiff,
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder) {
        final ICentreDomainTreeManagerAndEnhancer defaultCentre = getDefaultCentre(miType, webUiConfig);
        // applies diffCentre on top of defaultCentre to produce loadedCentre:
        return applyDifferences(defaultCentre, updatedDiff, getEntityType(miType), companionFinder);
    }
    
    /// Creates user-specific (!) default centre manager from Centre DSL configuration.
    ///
    /// IMPORTANT: this 'default centre' is the base of every centre.
    /// 'Fresh' and 'saved' centres are constructed from it and their diffs.
    /// 'PreviouslyRun' centres are constructed from it and the diff strings that clients keep.
    /// That is why it is very important to make it suitable for Web UI default values.
    /// All other centres will reuse such Web UI specific default values.
    ///
    /// Please note that 'default' centre is specific to the user on current thread ([IUserProvider]).
    /// All injector-based default values will be user-specific if they are defined as user-specific in domain logic.
    ///
    public static ICentreDomainTreeManagerAndEnhancer getDefaultCentre(final Class<? extends MiWithConfigurationSupport<?>> miType, final IWebUiConfig webUiConfig) {
        return applyWebUIDefaultValues(createDefaultCentre(miType, webUiConfig), getEntityType(miType));
    }
    
    /**
     * Returns {@code runAutomatically} parameter for the Centre DSL configuration defined by {@code miType}.
     * <p>
     * Centres defined as {@code runAutomatically} not only runs automatically on loading; criteria for such centres will be cleared before auto-running (see {@link CriteriaResource#put} for more details).
     * 
     * @param miType
     * @param webUiConfig
     * @return
     */
    public static boolean defaultRunAutomatically(final Class<? extends MiWithConfigurationSupport<?>> miType, final IWebUiConfig webUiConfig) {
        return ofNullable(webUiConfig.getCentres().get(miType)) // additional safety in case if for some reason there is no EntityCentre instance for miType
            .map(EntityCentre::isRunAutomatically)
            .orElse(false);
    }
    
    /// Initialises 'differences centre' from the persistent storage, if it exists.
    ///
    /// If no 'differences centre' exists -- the following steps are performed:
    ///
    /// 1. creates user-specific 'default centre';
    /// 2. saves 'default centre' as 'empty diff centre'.
    ///
    /// In case of non-base user the diff is initialised from base user's corresponding SAVED_CENTRE_NAMEd diff centre.
    ///
    /// @param saveAsSpecificName  surrogate name combined with save-as name, see [#saveAsSpecific(String, Optional)]
    /// @param name  surrogate name of the centre (fresh or saved);
    /// @param saveAsName  user-defined title of 'saveAs' centre configuration or empty [Optional] for unnamed centre
    ///
    private static Map<String, Object> updateDifferences(
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final User user,
            final String saveAsSpecificName,
            final String name,
            final Optional<String> saveAsName,
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder) {
        // the name consists of 'saveAsSpecificName' and 'DIFFERENCES_SUFFIX'
        final var saveAsSpecificDiffName = saveAsSpecificName + DIFFERENCES_SUFFIX;
        
        final Map<String, Object> resultantDiff;
        // WILL BE UPDATED IN EVERY CALL OF updateDifferencesCentre!

        final EntityCentreConfigCo co$EntityCentreConfig = companionFinder.find(EntityCentreConfig.class);

        // init (or update) diff centre from persistent storage if exists
        final var retrievedDiff = retrieveDiff(miType, user, saveAsSpecificDiffName, companionFinder);
        if (retrievedDiff.isPresent()) {
            resultantDiff = retrievedDiff.get();
        } else {
            // Default centre is used as a 'base' for all centres; all diffs are created comparing to default centre.
            // Default centre is now needed for both cases: base or non-base user.
            if (user.isBase() || of(LINK_CONFIG_TITLE).equals(saveAsName) || empty().equals(saveAsName)) { // for non-base user 'link' and 'default' configurations need to be derived from default user-specific configuration instead of base configuration
                // diff centre does not exist in persistent storage yet -- initialise EMPTY diff
                resultantDiff = saveNewEntityCentreManager(
                    createEmptyDifferences(),
                    miType,
                    user,
                    saveAsSpecificDiffName,
                    null,
                    companionFinder,
                    identity()
                );
                if (FRESH_CENTRE_NAME.equals(name)) { // configs have runAutomatically only in FRESH centre
                    findConfigOpt(miType, user, saveAsSpecificDiffName, companionFinder, FETCH_CONFIG_AND_INSTRUMENT.with("runAutomatically"))
                        .ifPresent(freshConfig -> {
                            final boolean upstreamRunAutomatically = of(LINK_CONFIG_TITLE).equals(saveAsName) /* link: always runAutomatically */ || defaultRunAutomatically(miType, webUiConfig) /* default/base: runAutomatically as in Centre DSL */;
                            co$EntityCentreConfig.saveWithRetry(freshConfig.setRunAutomatically(upstreamRunAutomatically));
                        });
                }
            } else { // non-base user
                // diff centre does not exist in persistent storage yet -- load diff from base user's configuration
                final var coUser = companionFinder.find(User.class, true);
                final User baseUser = coUser.findByEntityAndFetch(fetch(User.class).with(LAST_UPDATED_BY), user.getBasedOnUser());
                final var baseCentreDiffOpt = retrieveDiff(
                    miType,
                    baseUser,
                    saveAsSpecific(SAVED_CENTRE_NAME, saveAsName) + DIFFERENCES_SUFFIX,
                    companionFinder
                );
                // find description of the centre configuration to be copied from
                final var upstreamDesc = baseCentreDiffOpt.isPresent() ? updateCentreDesc(baseUser, miType, saveAsName, companionFinder) : null;
                final Optional<String> upstreamConfigUuid = baseCentreDiffOpt.isPresent() ? updateCentreConfigUuid(
                    baseUser,
                    miType,
                    saveAsName,
                    companionFinder
                ) : empty();
                // no need to provide selectionCrit ('null' parameter) for checking whether baseUser's configuration is inherited - it can never be inherited transitively
                final var upstreamRunAutomatically = baseCentreDiffOpt.isPresent() ? updateCentreRunAutomatically(
                    baseUser,
                    miType,
                    saveAsName,
                    companionFinder,
                    webUiConfig,
                    null
                ) : defaultRunAutomatically(miType, webUiConfig);
                // creates differences centre from the differences between base user's 'default centre' (which can be user specific, see IValueAssigner for properties dependent on User) and 'baseCentre'
                final Map<String, Object> differences = baseCentreDiffOpt.orElseGet(CentreUpdater::createEmptyDifferences);
                // promotes diff to persistent storage
                resultantDiff = saveNewEntityCentreManager(
                    differences,
                    miType,
                    user,
                    saveAsSpecificDiffName,
                    upstreamDesc,
                    companionFinder,
                    identity()
                );
                if (FRESH_CENTRE_NAME.equals(name)) { // inherited configs have uuid only in FRESH centre
                    if (upstreamConfigUuid.isPresent()) {
                        findConfigOpt(
                            miType,
                            user,
                            saveAsSpecificDiffName,
                            companionFinder,
                            FETCH_CONFIG_AND_INSTRUMENT.with("configUuid").with("runAutomatically")
                        )
                            .ifPresent(freshConfig -> co$EntityCentreConfig.saveWithRetry(freshConfig.setConfigUuid(upstreamConfigUuid.get()).setRunAutomatically(upstreamRunAutomatically)));
                    } else {
                        findConfigOpt(miType, user, saveAsSpecificDiffName, companionFinder, FETCH_CONFIG_AND_INSTRUMENT.with("runAutomatically"))
                            .ifPresent(freshConfig -> co$EntityCentreConfig.saveWithRetry(freshConfig.setRunAutomatically(upstreamRunAutomatically)));
                    }
                }
            }
        }
        return resultantDiff;
    }
    
    /**
     * Converts serialisable <code>value</code> representation to actual value, mostly from {@link String}. Two exceptions are {@link boolean} (from {@link boolean}) and {@link Money} (from {@link Map}).
     *  
     * @param value
     * @param root
     * @param managedTypeSupplier
     * @param property
     * @param companionFinder
     * @return
     */
    private static Object convertFrom(final Object value, final Class<AbstractEntity<?>> root, final Supplier<Class<?>> managedTypeSupplier, final String property, final ICompanionObjectFinder companionFinder) {
        final boolean isEntityItself = "".equals(property); // empty property means "entity itself"
        final Class<?> managedType = managedTypeSupplier.get();
        final Class<?> propertyType = isEntityItself ? managedType : determinePropertyType(managedType, property);
        if (Integer.class.isAssignableFrom(propertyType)) {
            return nullOrConvert(value, STRING_TO_INTEGER);
        } else if (Long.class.isAssignableFrom(propertyType)) {
            return nullOrConvert(value, STRING_TO_LONG);
        } else if (BigDecimal.class.isAssignableFrom(propertyType)) {
            return nullOrConvert(value, STRING_TO_BIG_DECIMAL);
        } else if (Money.class.isAssignableFrom(propertyType)) {
            return nullOrConvert(value, MAP_TO_MONEY);
        } else if (isDate(propertyType)) {
            return nullOrConvert(value, STRING_TO_LONG.andThen(LONG_TO_DATE));
        } else if (isEntityType(propertyType) && isCritOnlySingle(managedType, property)) {
            if (isPropertyDescriptor(propertyType)) {
                return nullOrConvert(value, PROPERTY_DESCRIPTOR_FROM_STRING);
            } else {
                return nullOrConvert(value, (final String str) -> entityWithMocksFromString(idOrKey -> {
                    final IEntityDao<AbstractEntity<?>> propertyCompanion = companionFinder.find((Class<AbstractEntity<?>>) propertyType, true);
                    final IEntityDao<AbstractEntity<?>> companion = companionFinder.find(root, true);
                    final fetch<AbstractEntity<?>> fetch = fetchForPropertyOrDefault(companion.getFetchProvider(), property).fetchModel();
                    // The entity is looked up with the data filter of the current user, as when criteria are applied on run (see `EntityResourceUtils`).
                    // The diff may name an entity that this user cannot see: a PREVIOUSLY_RUN diff string comes from the client, and an inherited configuration from another user.
                    // Such an entity is not found, and the criterion has no value.
                    if (idOrKey.startsWith(ID_PREFIX)) {
                        return (AbstractEntity<?>) propertyCompanion.findById(true, Long.valueOf(idOrKey.replaceFirst(quote(ID_PREFIX), "")), fetch);
                    } else {
                        return (AbstractEntity<?>) propertyCompanion.findByKeyAndFetch(true, fetch, idOrKey);
                    }
                }, str, (Class<AbstractEntity<?>>) propertyType));
            }
        } else {
            return value; // boolean and String values here
        }
    }
    
    /**
     * Converts <code>value</code> to serialisable representation, mostly into {@link String} format. Two exceptions are {@link boolean} (to {@link boolean}) and {@link Money} (to {@link Map}).
     * 
     * @param value
     * @param managedTypeSupplier
     * @param property
     * @return
     */
    private static Object convertTo(final Object value, final Supplier<Class<?>> managedTypeSupplier, final String property) {
        final boolean isEntityItself = "".equals(property); // empty property means "entity itself"
        final Class<?> managedType = managedTypeSupplier.get();
        final Class<?> propertyType = isEntityItself ? managedType : determinePropertyType(managedType, property);
        if (Integer.class.isAssignableFrom(propertyType) || Long.class.isAssignableFrom(propertyType) || BigDecimal.class.isAssignableFrom(propertyType)) {
            return nullOrConvert(value, TO_STRING);
        } else if (Money.class.isAssignableFrom(propertyType)) {
            return nullOrConvert(value, MONEY_TO_MAP);
        } else if (isDate(propertyType)) {
            return nullOrConvert(value, DATE_TO_LONG.andThen(TO_STRING));
        } else if (isEntityType(propertyType) && isCritOnlySingle(managedType, property)) {
            if (isPropertyDescriptor(propertyType)) {
                return nullOrConvert(value, PROPERTY_DESCRIPTOR_TO_STRING);
            } else {
                return nullOrConvert(value, ENTITY_TO_STRING);
            }
        } else {
            return value; // boolean and String values here
        }
    }
    
    /**
     * If <code>value</code> is <code>null</code> then returns <code>null</code>, otherwise treats the value as being of type <code>T</code> and converts using <code>conversionFunc</code> to value of type <code>M</code>.
     * 
     * @param value
     * @param conversionFunc
     * @return
     */
    private static <T> Object nullOrConvert(final Object value, final Function<T, ?> conversionFunc) {
        if (value == null) {
            return null;
        }
        try {
            return conversionFunc.apply((T) value);
        } catch (final Exception ex) {
            logger.warn("Error converting value.", ex);
            return null;
        }
    }
    
    /**
     * Creates 'diff' from 'centre' and 'defaultCentre' with meta-values (only those that are different) and other information.
     *
     * @param centre
     * @param defaultCentre
     * @param root
     * 
     * @return
     */
    static Map<String, Object> createDifferences(final ICentreDomainTreeManagerAndEnhancer centre, final ICentreDomainTreeManagerAndEnhancer defaultCentre, final Class<AbstractEntity<?>> root) {
        final Supplier<Class<?>> managedTypeSupplier = () -> centre.getEnhancer().getManagedType(root);
        
        final Map<String, Object> diff = createEmptyDifferences();
        final Map<String, Map<String, Object>> propertiesDiff = (Map<String, Map<String, Object>>) diff.get(PROPERTIES);
        
        final Class<?> managedType = managedTypeSupplier.get();
        for (final String property : centre.getFirstTick().checkedProperties(root)) { // lets go through centre's checked properties for the first tick (criteria) -- these will be fully synced to originalCentre's checked properties (due to the way centre is created: centre := defaultCentre + diff)
            if (!isPlaceholder(property)) { // placeholders were used in Swing UI to indicate empty places on selection criteria; need to be filtered out
                // when checking property type, we need to look for property in 'managedType' rather than in original 'root' type; this is due to ability to add adhoc calculated properties into selection criteria (like totalCost = quantity * price)
                if (isDoubleCriterion(managedType, property) && !isBooleanCriterion(managedType, property)) {
                    final Boolean exclusiveVal = centre.getFirstTick().getExclusive(root, property);
                    if (!equalsEx(exclusiveVal, defaultCentre.getFirstTick().getExclusive(root, property))) {
                        diff(property, propertiesDiff).put(EXCLUSIVE.name(), exclusiveVal);
                    }
                    final Boolean exclusive2Val = centre.getFirstTick().getExclusive2(root, property);
                    if (!equalsEx(exclusive2Val, defaultCentre.getFirstTick().getExclusive2(root, property))) {
                        diff(property, propertiesDiff).put(EXCLUSIVE2.name(), exclusive2Val);
                    }
                }
                final Class<?> propertyType = isEmpty(property) ? managedType : determinePropertyType(managedType, property);
                if (isDate(propertyType)) {
                    final DateRangePrefixEnum datePrefixVal = centre.getFirstTick().getDatePrefix(root, property);
                    if (!equalsEx(datePrefixVal, defaultCentre.getFirstTick().getDatePrefix(root, property))) {
                        diff(property, propertiesDiff).put(DATE_PREFIX.name(), nullOrConvert(datePrefixVal, DATE_PREFIX_TO_STRING));
                    }
                    final MnemonicEnum dateMnemonicVal = centre.getFirstTick().getDateMnemonic(root, property);
                    if (!equalsEx(dateMnemonicVal, defaultCentre.getFirstTick().getDateMnemonic(root, property))) {
                        diff(property, propertiesDiff).put(DATE_MNEMONIC.name(), nullOrConvert(dateMnemonicVal, DATE_MNEMONIC_TO_STRING));
                    }
                    final Boolean andBeforeVal = centre.getFirstTick().getAndBefore(root, property);
                    if (!equalsEx(andBeforeVal, defaultCentre.getFirstTick().getAndBefore(root, property))) {
                        diff(property, propertiesDiff).put(AND_BEFORE.name(), andBeforeVal);
                    }
                }
                
                final Boolean orNullVal = centre.getFirstTick().getOrNull(root, property);
                if (!equalsEx(orNullVal, defaultCentre.getFirstTick().getOrNull(root, property))) {
                    diff(property, propertiesDiff).put(OR_NULL.name(), orNullVal);
                }
                final Boolean notVal = centre.getFirstTick().getNot(root, property);
                if (!equalsEx(notVal, defaultCentre.getFirstTick().getNot(root, property))) {
                    diff(property, propertiesDiff).put(NOT.name(), notVal);
                }
                final Integer orGroupVal = centre.getFirstTick().getOrGroup(root, property);
                if (!equalsEx(orGroupVal, defaultCentre.getFirstTick().getOrGroup(root, property))) {
                    diff(property, propertiesDiff).put(OR_GROUP.name(), orGroupVal);
                }
                
                final Object valueVal = centre.getFirstTick().getValue(root, property);
                if (!equalsEx(valueVal, defaultCentre.getFirstTick().getValue(root, property))) {
                    diff(property, propertiesDiff).put(VALUE.name(), convertTo(valueVal, managedTypeSupplier, property));
                }
                if (isDoubleCriterion(managedType, property)) {
                    final Object value2Val = centre.getFirstTick().getValue2(root, property);
                    if (!equalsEx(value2Val, defaultCentre.getFirstTick().getValue2(root, property))) {
                        diff(property, propertiesDiff).put(VALUE2.name(), convertTo(value2Val, managedTypeSupplier, property));
                    }
                }
                if (isActivatableEntityOrUnionType(propertyType)) {
                    final boolean autocompleteActiveOnlyVal = centre.getFirstTick().getAutocompleteActiveOnly(root, property);
                    if (!equalsEx(autocompleteActiveOnlyVal, defaultCentre.getFirstTick().getAutocompleteActiveOnly(root, property))) {
                        diff(property, propertiesDiff).put(AUTOCOMPLETE_ACTIVE_ONLY.name(), autocompleteActiveOnlyVal);
                    }
                }
            }
        }
        
        extendDiffsWithNonIntrusiveDifferences(diff, centre.getSecondTick(), defaultCentre.getSecondTick(), root);
        
        // determine whether preferred view has been changed and add it to the diff if true
        final Integer preferredView = centre.getPreferredView();
        if (!equalsEx(preferredView, defaultCentre.getPreferredView())) {
            diff.put(PREFERRED_VIEW, preferredView);
        }
        
        return diff;
    }
    
    /**
     * Extends existing {@code diff} object with non-intrusive changes, taken from {@code secondTick}.
     * Non-intrusive changes remain existent for auto-runnable centres during auto-run -- unlike criteria and other changes, which are being cleared.
     * They contain sorting, visibility and order of columns, page capacity etc.
     * 
     * @param diff
     * @param secondTick - target result-set config
     * @param defaultSecondTick - base (default) result-set config, with which target config will be compared
     * @param root
     * @return
     */
    public static Map<String, Object> extendDiffsWithNonIntrusiveDifferences(final Map<String, Object> diff, final IAddToResultTickManager secondTick, final IAddToResultTickManager defaultSecondTick, final Class<AbstractEntity<?>> root) {
        final Map<String, Map<String, Object>> propertiesDiff = (Map<String, Map<String, Object>>) diff.get(PROPERTIES);

        // extract widths that are changed and add them to the diff
        for (final String property : secondTick.checkedProperties(root)) {
            final int widthVal = secondTick.getWidth(root, property);
            if (!equalsEx(widthVal, defaultSecondTick.getWidth(root, property))) {
                diff(property, propertiesDiff).put(WIDTH.name(), widthVal);
            }
            final int growFactorVal = secondTick.getGrowFactor(root, property);
            if (!equalsEx(growFactorVal, defaultSecondTick.getGrowFactor(root, property))) {
                diff(property, propertiesDiff).put(GROW_FACTOR.name(), growFactorVal);
            }
        }

        // Extract dynamic-column widths / grow factors / last-seen millis and add them to the diff.
        // Dynamic columns are emitted at request time by an IDynamicColumnBuilder, identified by their group-key value.
        // Their keys never appear in checkedProperties(root), so they are processed separately.
        // Any value present in the dynamic maps is considered an override.
        // The "default" is computed by the dynamic builder at emission time and is not available here.
        // Defensive filter: skip keys that *do* appear in checkedProperties.
        // Avoids colliding with the static branch above on the rare case of name reuse.
        final var checkedRootProps = new HashSet<>(secondTick.checkedProperties(root));
        final var widthsAndGrowFactors = secondTick.getDynamicWidthsAndGrowFactors();
        final var defaultWidthsAndGrowFactors = defaultSecondTick.getDynamicWidthsAndGrowFactors();
        final var lastSeen = secondTick.getDynamicLastSeenMap();
        final var defaultLastSeen = defaultSecondTick.getDynamicLastSeenMap();
        diffDynamic(widthsAndGrowFactors._1, defaultWidthsAndGrowFactors._1, WIDTH.name(), root, checkedRootProps, propertiesDiff);
        diffDynamic(widthsAndGrowFactors._2, defaultWidthsAndGrowFactors._2, GROW_FACTOR.name(), root, checkedRootProps, propertiesDiff);
        diffDynamic(lastSeen, defaultLastSeen, DYNAMIC_LAST_SEEN.name(), root, checkedRootProps, propertiesDiff);
        
        // determine whether usedProperties have been changed (as a whole) and add them to the diff if true
        final List<String> visibilityAndOrderPropertiesVal = secondTick.usedProperties(root);
        if (!equalsEx(visibilityAndOrderPropertiesVal, defaultSecondTick.usedProperties(root))) {
            diff.put(VISIBILITY_AND_ORDER, visibilityAndOrderPropertiesVal);
        }
        
        // determine whether orderedProperties have been changed (as a whole) and add them to the diff if true
        final List<Pair<String, Ordering>> sortingPropertiesVal = secondTick.orderedProperties(root);
        if (!equalsEx(sortingPropertiesVal, defaultSecondTick.orderedProperties(root))) {
            diff.put(SORTING, createSerialisableSortingProperties(sortingPropertiesVal));
        }
        
        // determine whether pageCapacity has been changed and add it to the diff if true
        final int pageCapacityVal = secondTick.getPageCapacity();
        if (!equalsEx(pageCapacityVal, defaultSecondTick.getPageCapacity())) {
            diff.put(PAGE_CAPACITY, pageCapacityVal);
        }
        
        // determine whether visibleRowsCount has been changed and add it to the diff if true
        final int visibleRowsCountVal = secondTick.getVisibleRowsCount();
        if (!equalsEx(visibleRowsCountVal, defaultSecondTick.getVisibleRowsCount())) {
            diff.put(VISIBLE_ROWS_COUNT, visibleRowsCountVal);
        }
        
        // determine whether numberOfHeaderLines has been changed and add it to the diff if true
        final int numberOfHeaderLinesVal = secondTick.getNumberOfHeaderLines();
        if (!equalsEx(numberOfHeaderLinesVal, defaultSecondTick.getNumberOfHeaderLines())) {
            diff.put(NUMBER_OF_HEADER_LINES, numberOfHeaderLinesVal);
        }
        return diff;
    }
    
    /**
     * Provides a kind warning about <code>property</code> disappearance from <code>from</code> and <code>valueKind</code> that was affected.
     * 
     * @param from
     * @param valueKind
     * @param property
     */
    private static void warnSubValueRemovalFrom(final String from, final String valueKind, final String property) {
        logger.warn(format("[%s] diff sub-value ignored. Property [%s] does not exist in %s (removed from Centre DSL config or even from domain type).", valueKind, property, from));
    }
    
    /**
     * Provides a kind warning about <code>property</code> disappearance from <code>from</code> and <code>valueKind</code> that was affected.
     * 
     * @param from
     * @param valueKind
     * @param diff
     * @param property
     */
    private static void warnPropRemovalFrom(final String from, final String valueKind, final Map<String, Object> diff, final String property) {
        logger.warn(format("Property [%s] diff value [%s] ignored. Property [%s] does not exist in %s (removed from Centre DSL config or even from domain type).", valueKind, diff.get(valueKind), property, from));
    }
    
    /**
     * Processes property value of <code>valueKind</code> taking it from <code>diff</code> and applying <code>valueApplier</code>.
     * If property was removed (<code>propertyPresent = false</code>) then warns about it. 
     * 
     * @param diff
     * @param valueKind
     * @param propertyPresent
     * @param removedFrom
     * @param valueApplier
     * @param property
     */
    private static void processValue(final Map<String, Object> diff, final String valueKind, final boolean propertyPresent, final String removedFrom, final Consumer<Object> valueApplier, final String property) {
        if (diff.containsKey(valueKind)) {
            if (propertyPresent) {
                valueApplier.accept(diff.get(valueKind));
            } else {
                warnPropRemovalFrom(removedFrom, valueKind, diff, property);
            }
        }
    }

    /// Iterates `source` (a dynamic-column map) and appends an entry to `propertiesDiff` under `diffName`.
    /// Done for every key whose value differs from `defaultSource`.
    /// Skips keys whose root class is not `root` or whose property name appears in `checkedRootProps`.
    /// Used by [#extendDiffsWithNonIntrusiveDifferences(Map, IAddToResultTickManager, IAddToResultTickManager, Class)].
    ///
    private static <V> void diffDynamic(
        final Map<Pair<Class<?>, String>, V> source,
        final Map<Pair<Class<?>, String>, V> defaultSource,
        final String diffName,
        final Class<AbstractEntity<?>> root,
        final Set<String> checkedRootProps,
        final Map<String, Map<String, Object>> propertiesDiff
    ) {
        source.forEach((key, value) -> {
            if (
                root.equals(key.getKey())
                && !checkedRootProps.contains(key.getValue())
                && !equalsEx(value, defaultSource.get(key))
            ) {
                diff(key.getValue(), propertiesDiff).put(diffName, value);
            }
        });
    }
    
    /**
     * Applies the differences from 'differences centre' on top of 'target centre'.
     *
     * @param targetCentre
     * @param differencesCentre
     * @param root
     * @param companionFinder -- to process crit-only single entity-typed values
     * @return
     */
    static ICentreDomainTreeManagerAndEnhancer applyDifferences(final ICentreDomainTreeManagerAndEnhancer targetCentre, final Map<String, Object> differences, final Class<AbstractEntity<?>> root, final ICompanionObjectFinder companionFinder) {
        final Supplier<Class<?>> managedTypeSupplier = () -> targetCentre.getEnhancer().getManagedType(root);
        final Map<String, Map<String, Object>> propertiesDiff = (Map<String, Map<String, Object>>) differences.get(PROPERTIES);
        
        for (final Entry<String, Map<String, Object>> propertyDiff: propertiesDiff.entrySet()) {
            final String property = propertyDiff.getKey();
            final Map<String, Object> diff = propertyDiff.getValue();
            
            final boolean selectionCriteriaContains = targetCentre.getFirstTick().checkedProperties(root).contains(property);
            
            processValue(diff, EXCLUSIVE.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setExclusive(root, property, (Boolean) value), property);
            processValue(diff, EXCLUSIVE2.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setExclusive2(root, property, (Boolean) value), property);
            processValue(diff, DATE_PREFIX.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setDatePrefix(root, property, (DateRangePrefixEnum) nullOrConvert(value, STRING_TO_DATE_PREFIX)), property);
            processValue(diff, DATE_MNEMONIC.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setDateMnemonic(root, property, (MnemonicEnum) nullOrConvert(value, STRING_TO_DATE_MNEMONIC)), property);
            processValue(diff, AND_BEFORE.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setAndBefore(root, property, (Boolean) value), property);
            processValue(diff, OR_NULL.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setOrNull(root, property, (Boolean) value), property);
            processValue(diff, NOT.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setNot(root, property, (Boolean) value), property);
            processValue(diff, OR_GROUP.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setOrGroup(root, property, (Integer) value), property);
            processValue(diff, VALUE.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setValue(root, property, convertFrom(value, root, managedTypeSupplier, property, companionFinder)), property);
            processValue(diff, VALUE2.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setValue2(root, property, convertFrom(value, root, managedTypeSupplier, property, companionFinder)), property);
            processValue(diff, AUTOCOMPLETE_ACTIVE_ONLY.name(), selectionCriteriaContains, "selection criteria", (value) -> targetCentre.getFirstTick().setAutocompleteActiveOnly(root, property, (Boolean) value), property);
            
            final boolean resultSetContains = targetCentre.getSecondTick().checkedProperties(root).contains(property);

            if (resultSetContains || !diff.containsKey(DYNAMIC_LAST_SEEN.name())) {
                // Static path (resultSetContains == true) or genuinely-disappeared / legacy entry.
                // `processValue` applies when `resultSetContains` is true and warns-and-drops when false.
                // This preserves upstream warn-and-drop semantics for the latter so the diff self-cleans on the next commit.
                processValue(diff, WIDTH.name(), resultSetContains, "result-set", (value) -> targetCentre.getSecondTick().setWidth(root, property, (int) value), property);
                processValue(diff, GROW_FACTOR.name(), resultSetContains, "result-set", (value) -> targetCentre.getSecondTick().setGrowFactor(root, property, (int) value), property);
            }
            else {
                // The presence of DYNAMIC_LAST_SEEN marks this entry as a *dynamic column* override.
                // The producer always writes lastSeen alongside any dynamic width/growFactor resize.
                // Route WIDTH / GROW_FACTOR / DYNAMIC_LAST_SEEN to the dynamic maps.
                // If the key is orphan or stale, the eviction sweep discards it.
                // See `CriteriaResource.refreshAndEvictDynamicEntries`.
                if (diff.containsKey(WIDTH.name())) {
                    targetCentre.getSecondTick().setDynamicWidth(root, property, (int) diff.get(WIDTH.name()));
                }
                if (diff.containsKey(GROW_FACTOR.name())) {
                    targetCentre.getSecondTick().setDynamicGrowFactor(root, property, (int) diff.get(GROW_FACTOR.name()));
                }
                // `lastSeen` is kept between the epoch and the current time.
                // A PREVIOUSLY_RUN diff string comes from the client, so its `lastSeen` may be any number, and the column-width action copies it to FRESH.
                // The eviction sweep counts whole days since `lastSeen`, and that count overflows `int` for values far from the current time.
                // Keeping it in range also repairs a centre that was saved with such a value.
                final long lastSeen = ((Number) diff.get(DYNAMIC_LAST_SEEN.name())).longValue();
                targetCentre.getSecondTick().setDynamicLastSeen(root, property, clamp(lastSeen, 0L, currentTimeMillis()));
            }
        }
        
        // process EGI column visibility / order
        final List<String> visibilityAndOrder = (List<String>) differences.get(VISIBILITY_AND_ORDER);
        if (visibilityAndOrder != null) { // if it exists then it was explicitly changed by user; whole snapshot will be applied against target centre
            // apply resultant properties on top of targetCentre (default config)
            final List<String> targetUsedProperties = targetCentre.getSecondTick().usedProperties(root);
            for (final String targetUsedProperty: targetUsedProperties) { // remove (un-use) all previous props
                targetCentre.getSecondTick().use(root, targetUsedProperty, false);
            }
            for (final String newUsedProperty : visibilityAndOrder) { // apply (use) all new props
                if (targetCentre.getSecondTick().checkedProperties(root).contains(newUsedProperty)) {
                    targetCentre.getSecondTick().use(root, newUsedProperty, true);
                } else {
                    warnSubValueRemovalFrom("result-set", VISIBILITY_AND_ORDER, newUsedProperty);
                }
            }
        }
        
        // process EGI data sorting
        final ArrayList<LinkedHashMap<String, String>> sorting = (ArrayList<LinkedHashMap<String, String>>) differences.get(SORTING);
        if (sorting != null) { // if it exists then it was explicitly changed by user; whole snapshot will be applied against target centre
            // need to clear all previous orderings:
            final List<Pair<String, Ordering>> sortingProperties = new ArrayList<>(targetCentre.getSecondTick().orderedProperties(root));
            for (final Pair<String, Ordering> sortingProperty: sortingProperties) {
                if (ASCENDING == sortingProperty.getValue()) {
                    targetCentre.getSecondTick().toggleOrdering(root, sortingProperty.getKey());
                }
                targetCentre.getSecondTick().toggleOrdering(root, sortingProperty.getKey());
            }
            // and apply new ones from diff:
            for (final LinkedHashMap<String, String> propertyAndDirectionMapped: sorting) {
                final Entry<String, String> propertyAndDirection = propertyAndDirectionMapped.entrySet().iterator().next();
                final String property = propertyAndDirection.getKey();
                final Ordering direction = valueOf(propertyAndDirection.getValue());
                if (targetCentre.getSecondTick().checkedProperties(root).contains(property)) {
                    targetCentre.getSecondTick().toggleOrdering(root, property);
                    if (DESCENDING == direction) {
                        targetCentre.getSecondTick().toggleOrdering(root, property);
                    }
                } else {
                    warnSubValueRemovalFrom("result-set", SORTING, property);
                }
            }
        }
        
        // process EGI pageCapacity, visibleRowsCount and numberOfHeaderLines
        final Integer pageCapacity = (Integer) differences.get(PAGE_CAPACITY);
        if (pageCapacity != null) { // if it exists then it was explicitly changed by user; will be applied against target centre
            targetCentre.getSecondTick().setPageCapacity(pageCapacity);
        }
        final Integer visibleRowsCount = (Integer) differences.get(VISIBLE_ROWS_COUNT);
        if (visibleRowsCount != null) { // if it exists then it was explicitly changed by user; will be applied against target centre
            targetCentre.getSecondTick().setVisibleRowsCount(visibleRowsCount);
        }
        final Integer numberOfHeaderLines = (Integer) differences.get(NUMBER_OF_HEADER_LINES);
        if (numberOfHeaderLines != null) { // if it exists then it was explicitly changed by user; will be applied against target centre
            targetCentre.getSecondTick().setNumberOfHeaderLines(numberOfHeaderLines);
        }
        final Integer preferredView = (Integer) differences.get(PREFERRED_VIEW);
        if (preferredView != null) { // if it exists then it was explicitly changed by user; will be applied against target centre
            targetCentre.setPreferredView(preferredView);
        }
        return targetCentre;
    }
    
    /**
     * Takes property differences from <code>diff</code>. Creates empty property differences inside <code>diff</code> if they are empty. 
     * 
     * @param property
     * @param diff
     * @return
     */
    static Map<String, Object> propDiff(final String property, final Map<String, Object> diff) {
        final Map<String, Map<String, Object>> propertiesDiff = (Map<String, Map<String, Object>>) diff.get(PROPERTIES);
        return diff(property, propertiesDiff);
    }
    
    /**
     * Takes property differences from <code>propertiesDiff</code> part of overall diff. Creates empty property differences inside <code>propertiesDiff</code> if they are empty.
     * 
     * @param property
     * @param propertiesDiff
     * @return
     */
    private static Map<String, Object> diff(final String property, final Map<String, Map<String, Object>> propertiesDiff) {
        final Map<String, Object> propertyDiff = propertiesDiff.get(property);
        if (propertyDiff == null) {
            final Map<String, Object> newPropertyDiff = new LinkedHashMap<>();
            propertiesDiff.put(property, newPropertyDiff);
            return newPropertyDiff;
        }
        return propertyDiff;
    }
    
    /**
     * Creates empty diff.
     * 
     * @return
     */
    public static Map<String, Object> createEmptyDifferences() {
        final Map<String, Object> diff = new LinkedHashMap<>();
        final Map<String, Map<String, Object>> propertiesDiff = new LinkedHashMap<>();
        diff.put(PROPERTIES, propertiesDiff);
        return diff;
    }
    
    /**
     * Creates serialisable representation of sorting properties to be used in diff object.
     * This representation should be exactly the same as the representation returning after diff deserialisation.
     * This is because further restoring logic ({@link #applyDifferences(ICentreDomainTreeManagerAndEnhancer, Map, Class, ICompanionObjectFinder)} method)
     * requires <code>ArrayList<LinkedHashMap<String, String>></code> and when base configuration is loaded the diff object is created on-the-fly 
     * by {@link #createDifferences(ICentreDomainTreeManagerAndEnhancer, ICentreDomainTreeManagerAndEnhancer, Class)} method and not directly deserialised.
     * 
     * @param sortingPropertiesVal
     * @return
     */
    private static List<LinkedHashMap<String, String>> createSerialisableSortingProperties(final List<Pair<String, Ordering>> sortingPropertiesVal) {
        return sortingPropertiesVal.stream().map(CentreUpdater::pairToMap).collect(toCollection(ArrayList::new));
    }
    
    /**
     * Creates raw serialisable map from pair of property name and its {@link Ordering}.
     * 
     * @param pair
     * @return
     */
    private static LinkedHashMap<String, String> pairToMap(final Pair<String, Ordering> pair) {
        final LinkedHashMap<String, String> map = new LinkedHashMap<>();
        // pair.getValue() should not be null, but added handling of nulls just in case to avoid potential risks in future
        if (pair.getValue() != null) {
            map.put(pair.getKey(), pair.getValue().name());
        } else {
            logger.warn(format("NULL value for [%s].", pair.getKey()));
        }
        return map;
    }
    
    /**
     * Applies correct default values to be in sync with Web UI ones on top of 'centre'.
     * <p>
     * Currently, only String-typed properties in Web UI have different default values (<code>null</code> instead of ""). This method traverses all String-typed properties and
     * provides correct default values for them.
     * <p>
     * Please, refer to method {@link DynamicQueryBuilder#getEmptyValue(Class, boolean)} for more details on standard default values.
     *
     * @param centre
     * @param root
     */
    private static ICentreDomainTreeManagerAndEnhancer applyWebUIDefaultValues(final ICentreDomainTreeManagerAndEnhancer centre, final Class<AbstractEntity<?>> root) {
        for (final String includedProperty : centre.getRepresentation().includedProperties(root)) {
            if (!isDummyMarker(includedProperty)) {
                final String property = reflectionProperty(includedProperty);
                final boolean isEntityItself = "".equals(property); // empty property means "entity itself"
                final Class<?> propertyType = isEntityItself ? managedType(root, centre) : determinePropertyType(managedType(root, centre), property);

                if (isString(propertyType) || isRichText(propertyType)) {
                    centre.getRepresentation().getFirstTick().setValueByDefault(root, includedProperty, null);
                }
            }
        }
        return centre;
    }

    /**
     * Returns the 'managed type' for the 'centre' manager.
     *
     * @param root
     * @param centre
     * @return
     */
    protected static Class<?> managedType(final Class<AbstractEntity<?>> root, final ICentreDomainTreeManagerAndEnhancer centre) {
        return centre.getEnhancer().getManagedType(root);
    }
    
}
