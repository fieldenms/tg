package ua.com.fielden.platform.web.resources.webui;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.representation.Representation;
import org.restlet.resource.Get;
import org.restlet.resource.Post;
import org.restlet.resource.Put;
import ua.com.fielden.platform.criteria.generator.ICriteriaGenerator;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.IAddToResultTickManager;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer;
import ua.com.fielden.platform.domaintree.impl.CalculatedProperty;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.entity_centre.review.criteria.EnhancedCentreEntityQueryCriteria;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.TokenUtils;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.types.either.Either;
import ua.com.fielden.platform.types.tuples.T2;
import ua.com.fielden.platform.ui.config.EntityCentreConfig;
import ua.com.fielden.platform.ui.config.EntityCentreConfigCo;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.utils.Pair;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.centre.CentreContext;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.centre.ICentreConfigSharingModel;
import ua.com.fielden.platform.web.centre.IQueryEnhancer;
import ua.com.fielden.platform.web.centre.api.EntityCentreConfig.ResultSetProp;
import ua.com.fielden.platform.web.centre.api.context.CentreContextConfig;
import ua.com.fielden.platform.web.centre.api.resultset.ICustomPropsAssignmentHandler;
import ua.com.fielden.platform.web.centre.api.resultset.IRenderingCustomiser;
import ua.com.fielden.platform.web.centre.api.resultset.PropDef;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.lang.String.format;
import static java.lang.System.currentTimeMillis;
import static java.util.Optional.*;
import static java.util.UUID.randomUUID;
import static java.util.concurrent.TimeUnit.SECONDS;
import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toSet;
import static org.joda.time.DateTimeConstants.MILLIS_PER_DAY;
import static org.joda.time.Days.daysBetween;
import static ua.com.fielden.platform.data.generator.IGenerator.FORCE_REGENERATION_KEY;
import static ua.com.fielden.platform.data.generator.IGenerator.shouldForceRegeneration;
import static ua.com.fielden.platform.error.Result.failure;
import static ua.com.fielden.platform.error.Result.successful;
import static ua.com.fielden.platform.security.tokens.TokenUtils.authoriseCentreReading;
import static ua.com.fielden.platform.security.tokens.TokenUtils.authoriseCriteria;
import static ua.com.fielden.platform.streaming.ValueCollectors.toLinkedHashMap;
import static ua.com.fielden.platform.types.either.Either.left;
import static ua.com.fielden.platform.types.either.Either.right;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.CollectionUtil.linkedMapOf;
import static ua.com.fielden.platform.utils.EntityUtils.areEqual;
import static ua.com.fielden.platform.web.centre.CentreConfigUtils.*;
import static ua.com.fielden.platform.web.centre.CentreUpdater.*;
import static ua.com.fielden.platform.web.centre.CentreUpdater.removeCentres;
import static ua.com.fielden.platform.web.centre.CentreUpdaterUtils.*;
import static ua.com.fielden.platform.web.centre.CentreUtils.isFreshCentreChanged;
import static ua.com.fielden.platform.web.centre.WebApiUtils.LINK_CONFIG_TITLE;
import static ua.com.fielden.platform.web.centre.api.impl.DynamicColumn.*;
import static ua.com.fielden.platform.web.factories.webui.ResourceFactoryUtils.extractSaveAsName;
import static ua.com.fielden.platform.web.factories.webui.ResourceFactoryUtils.wasLoadedPreviouslyAndConfigUuid;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.*;
import static ua.com.fielden.platform.web.resources.webui.CriteriaIndication.*;
import static ua.com.fielden.platform.web.resources.webui.EntityValidationResource.VALIDATION_COUNTER;
import static ua.com.fielden.platform.web.resources.webui.MultiActionUtils.*;
import static ua.com.fielden.platform.web.utils.EntityResourceUtils.getEntityType;
import static ua.com.fielden.platform.web.utils.WebUiResourceUtils.*;

/// Web resource for selection criteria — a back-end mechanism for criteria retrieval.
/// Provides the base implementation for handling the following requests:
///
/// - `GET` requests to retrieve an entity.
///
public class CriteriaResource extends AbstractWebResource {
    private final static Logger LOGGER = LogManager.getLogger(CriteriaResource.class);
    private static final String CONFIG_COULD_NOT_BE_SHARED_WITH_BASE_USER = "No configuration can be shared with base users (%s).";
    private static final String LINK_CONFIG_COULD_NOT_BE_SHARED = "Link configurations cannot be shared.";
    private static final String CONFLICTING_TITLE_SUFFIX = " (shared%s)";
    private static final String COULD_NOT_LOAD_CONFLICTING_SHARED_CONFIGURATION = "Cannot load a shared configuration with conflicting title [%s].";
    private static final String LINK_CONFIG_COULD_NOT_BE_LOADED = "A link configuration could not be loaded. Please try again.";

    /// A map of `user+miType`-based locks used for centre execution control (running).
    /// It emulates a queue to ensure that run requests for the same user and centre
    /// (regardless of the `saveAsName` value) are executed sequentially.
    ///
    private static final ConcurrentHashMap<T2<User, Class<? extends MiWithConfigurationSupport<?>>>, Lock> locks = new ConcurrentHashMap<>();

    /// Timeout in seconds to wait for an active lock.
    /// In practice, there should be fewer than 10 concurrent self-requests, each running for roughly one second.
    /// If this timeout is insufficient, the request will proceed concurrently (as it did before the locking mechanism was introduced),
    /// instead of throwing an exception.
    /// Hypothetically, this approach provides a better user experience.
    ///
    private static final long RUNNING_LOCK_TIMEOUT = 10;

    /// Number of days after which an unused persisted dynamic-column entry is discarded.
    /// The threshold is evaluated using full days in the server's default time zone.
    /// See [#refreshAndEvictDynamicEntries(IAddToResultTickManager, Class, Consumer, Set)].
    ///
    private static final int DYNAMIC_ENTRY_EVICTION_DAYS = 30;

    /// Minimal age of a recorded `lastSeen` before the maintenance sweep re-stamps ("bumps") it.
    /// Throttles silent persistence for actively used centres to at most one adjustment per bump interval per configuration.
    /// Re-stamping on every emission would instead rewrite FRESH and SAVED on each run / page navigation.
    /// Day granularity is lossless for the eviction decision: eviction fires only after strictly more than [#DYNAMIC_ENTRY_EVICTION_DAYS] whole days since the recorded `lastSeen`.
    /// So even with `lastSeen` lagging behind the actual use by up to a day, at least [#DYNAMIC_ENTRY_EVICTION_DAYS] days of actual non-use are guaranteed before eviction.
    ///
    private static final long DYNAMIC_LAST_SEEN_BUMP_INTERVAL_MILLIS = MILLIS_PER_DAY;

    private final RestServerUtil restUtil;
    private final ICompanionObjectFinder companionFinder;
    private final ICriteriaGenerator critGenerator;
    private final EntityCentre<AbstractEntity<?>> centre;
    private final IWebUiConfig webUiConfig;
    private final IUserProvider userProvider;
    private final EntityFactory entityFactory;
    private final ICentreConfigSharingModel sharingModel;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;
    private User user;
    private Class<? extends MiWithConfigurationSupport<?>> miType;

    public CriteriaResource(
            final RestServerUtil restUtil,
            final EntityCentre<AbstractEntity<?>> centre,
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder,
            final IUserProvider userProvider,
            final IDeviceProvider deviceProvider,
            final IDates dates,
            final ICriteriaGenerator critGenerator,
            final EntityFactory entityFactory,
            final ICentreConfigSharingModel sharingModel,
            final IAuthorisationModel authorisationModel,
            final ISecurityTokenProvider securityTokenProvider,
            final Context context,
            final Request request,
            final Response response) {
        super(context, request, response, deviceProvider, dates);

        this.restUtil = restUtil;
        this.companionFinder = companionFinder;

        this.centre = centre;
        this.critGenerator = critGenerator;

        this.webUiConfig = webUiConfig;
        this.userProvider = userProvider;
        this.entityFactory = entityFactory;
        this.sharingModel = sharingModel;
        this.authorisationModel = authorisationModel;
        this.securityTokenProvider = securityTokenProvider;
    }

    /// Handles `GET` requests triggered by the `tg-selection-criteria.retrieve()` method for a new entity.
    ///
    @Get
    @Override
    public Representation get() {
        return handleUndesiredExceptions(getResponse(), () -> {
            miType = centre.getMenuItemType();
            user = userProvider.getUser();
            final T2<Boolean, Optional<String>> wasLoadedPreviouslyAndConfigUuid = wasLoadedPreviouslyAndConfigUuid(getRequest());
            final boolean wasLoadedPreviously = wasLoadedPreviouslyAndConfigUuid._1;
            final Optional<String> configUuid = wasLoadedPreviouslyAndConfigUuid._2;
            final T2<Optional<String>, Optional<String>> saveAsNameAndConfigUuid;
            if (!getQuery().isEmpty()) {
                saveAsNameAndConfigUuid = loadLinkConfig(user, miType, webUiConfig, companionFinder);
            } else if (configUuid.isPresent()) {
                saveAsNameAndConfigUuid = loadConfigByUuid(configUuid.get(), user, miType, webUiConfig, companionFinder, sharingModel);
            } else {
                saveAsNameAndConfigUuid = loadPreferredConfig(
                    wasLoadedPreviously,
                    user,
                    miType,
                    webUiConfig,
                    companionFinder,
                    sharingModel
                );
            }
            final var actualSaveAsName = saveAsNameAndConfigUuid._1;
            final var resolvedConfigUuid = saveAsNameAndConfigUuid._2;
            final var updatedFreshCentre = updateCentre(
                user,
                miType,
                FRESH_CENTRE_NAME,
                actualSaveAsName,
                webUiConfig,
                companionFinder
            );
            final var customDesc = updateCentreDesc(user, miType, actualSaveAsName, companionFinder);
            return createCriteriaRetrievalEnvelope(
                updatedFreshCentre,
                miType,
                actualSaveAsName,
                user,
                restUtil,
                companionFinder,
                critGenerator,
                customDesc,
                resolvedConfigUuid,
                webUiConfig,
                sharingModel
            );
        }, restUtil);
    }

    /// Loads the link configuration of `user`, as opening a centre URI with criteria parameters does.
    ///
    /// Its FRESH and SAVED centres are created, if not yet created.
    /// FRESH is cleared, so that the parameters are applied to an empty configuration on the client.
    ///
    /// Returns a pair containing the resulting `saveAsName` and `configUuid`.
    ///
    static T2<Optional<String>, Optional<String>> loadLinkConfig(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        // start loading of link configuration with parameters;
        // create two empty FRESH / SAVED centres if not yet created;
        // return saveAsName and generated configUuid for further processing
        final var saveAsNameAndConfigUuid = prepareLinkConfigInfrastructure(user, miType, webUiConfig, companionFinder);
        final var actualSaveAsName = saveAsNameAndConfigUuid._1;
        // empty link config is taken from SAVED surrogate centre (which is always empty);
        final var emptyCentre = updateCentre(
            user,
            miType,
            SAVED_CENTRE_NAME,
            actualSaveAsName,
            webUiConfig,
            companionFinder
        );
        // Clear current 'link' surrogate FRESH centre.
        // This makes it empty before the new selection criteria parameters are applied.
        // They are applied on the client, after the response to this request is delivered.
        commitCentreWithoutConflicts(
            user,
            miType,
            FRESH_CENTRE_NAME,
            actualSaveAsName,
            emptyCentre,
            null /* newDesc */,
            webUiConfig,
            companionFinder
        );
        return saveAsNameAndConfigUuid;
    }

    /// Loads the configuration of `user` with `configUuid`, as opening a centre URI with that uuid does.
    ///
    /// Link, own save-as, inherited from base and inherited from shared configurations are looked through.
    /// Default configurations have no uuid, so they are never found.
    /// A configuration not loaded by `user` yet is loaded for the first time from the configuration of its creator.
    /// One already loaded is updated from upstream, if it is inherited.
    /// The loaded configuration becomes preferred, unless it is a link or inherited from shared.
    ///
    /// Returns a pair containing the resulting `saveAsName` and `configUuid`.
    ///
    static T2<Optional<String>, Optional<String>> loadConfigByUuid(
        final String configUuid,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder,
        final ICentreConfigSharingModel sharingModel
    ) {
        // start loading of configuration defined by concrete uuid;
        // we look only through [link, own save-as, inherited from base, inherited from shared] set of configurations;
        // default configurations are excluded in the lookup;
        // only FRESH kind are looked for;
        final var freshConfigOpt = findConfigOptByUuid(
            configUuid,
            user,
            miType,
            FRESH_CENTRE_NAME,
            companionFinder
        );
        final T2<Optional<String>, Boolean> actualSaveAsNameAndSharedIndicator;
        if (freshConfigOpt.isPresent()) {
            // for current user we already have FRESH configuration with uuid loaded;
            final var preliminarySaveAsName = of(obtainTitleFrom(freshConfigOpt.get().getTitle(), FRESH_CENTRE_NAME));
            // updating is required from upstream configuration (but not for link configuration);
            if (!LINK_CONFIG_TITLE.equals(preliminarySaveAsName.get())) {
                actualSaveAsNameAndSharedIndicator = updateFromUpstream(
                    configUuid,
                    preliminarySaveAsName,
                    user,
                    miType,
                    webUiConfig,
                    companionFinder,
                    sharingModel
                );
            } else {
                actualSaveAsNameAndSharedIndicator = t2(preliminarySaveAsName, false);
            }
        } else {
            // Without a FRESH configuration, there is no link or own save-as configuration with the specified uuid.
            // However, a base or shared configuration of another user may have it.
            final var upstreamConfig = validateUuidAndGetUpstreamConfig(configUuid, user, miType, companionFinder)
                .orElseThrow(Result::asRuntime);
            actualSaveAsNameAndSharedIndicator = firstTimeLoadingFrom(
                upstreamConfig,
                user,
                miType,
                webUiConfig,
                companionFinder,
                sharingModel
            );
        }
        final var actualSaveAsName = actualSaveAsNameAndSharedIndicator._1;
        final var isInheritedFromShared = actualSaveAsNameAndSharedIndicator._2;
        // configuration being loaded need to become preferred
        if (!LINK_CONFIG_TITLE.equals(actualSaveAsName.get()) && !isInheritedFromShared) {
            makePreferred(user, miType, actualSaveAsName, companionFinder, webUiConfig);
        }
        return t2(actualSaveAsName, of(configUuid));
    }

    /// Loads the configuration of `user` that a centre opens with by default.
    /// That is when its URI has neither a uuid nor criteria parameters.
    ///
    /// On the first loading, it is the preferred configuration, updated from upstream if it is inherited.
    /// Afterwards, it is the default configuration, which becomes preferred.
    ///
    /// Returns a pair containing the resulting `saveAsName` and `configUuid`.
    ///
    static T2<Optional<String>, Optional<String>> loadPreferredConfig(
        final boolean wasLoadedPreviously,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder,
        final ICentreConfigSharingModel sharingModel
    ) {
        final Optional<String> actualSaveAsName;
        final Optional<String> resolvedConfigUuid;
        // client-driven first time loading of centre's selection criteria
        if (!wasLoadedPreviously) {
            // preferred configuration should be loaded
            final var preliminarySaveAsName = retrievePreferredConfigName(user, miType, companionFinder, webUiConfig);
            resolvedConfigUuid = updateCentreConfigUuid(user, miType, preliminarySaveAsName, companionFinder);
            // Preferred config can be inherited from base / shared.
            // Link configs can not be preferred, so there is no need to check for them here.
            if (resolvedConfigUuid.isPresent()) {
                // it needs updating from upstream -- only for the configs that has configUuid aka non-default
                actualSaveAsName = updateFromUpstream(
                    resolvedConfigUuid.get(),
                    preliminarySaveAsName,
                    user,
                    miType,
                    webUiConfig,
                    companionFinder,
                    sharingModel
                )._1;
            } else {
                actualSaveAsName = preliminarySaveAsName;
            }
        } else {
            // First time loading has occurred earlier, so the default configuration (without uuid) is preferred.
            actualSaveAsName = empty();
            // Most likely a save-as configuration has just been left, so the preferred config needs updating.
            // Otherwise, the user may have gone to another centre and back from a loaded default config.
            // In that case, this call makes the default config preferred again.
            makePreferred(user, miType, actualSaveAsName, companionFinder, webUiConfig);
            resolvedConfigUuid = empty();
        }
        return t2(actualSaveAsName, resolvedConfigUuid);
    }

    /// Validates `configUuid` to ensure the configuration exists and can be shared with the current `user`.
    ///
    private static Either<Result, EntityCentreConfig> validateUuidAndGetUpstreamConfig(
        final String configUuid,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final ICompanionObjectFinder companionFinder
    ) {
        // we look only for owners; "owning" is indicated by presence of SAVED configuration with the specified uuid
        final var savedConfigOptForOtherUser = findConfigOptByUuid(configUuid, miType, SAVED_CENTRE_NAME, companionFinder);
        if (savedConfigOptForOtherUser.isEmpty()) {
            // configuration does not exist (no SAVED surrogate centre) -- legitimate error; this can happen if configuration has been already deleted or didn't exist due to URI mistyping
            return left(failure(CONFIG_DOES_NOT_EXIST));
        } else if (user.isBase()) {
            // current user is base user;
            // we have configuration owner not equal to current user (because FRESH config with this uuid for current user didn't exist);
            // base user is not based on any other;
            // so from two categories [base, shared] we can only consider [shared];
            // so, at this stage, we prohibit loading of [inherited from shared] configurations for base users -- not really practical scenario and possibly will never be required
            return left(failure(format(CONFIG_COULD_NOT_BE_SHARED_WITH_BASE_USER, user)));
        } else if (LINK_CONFIG_TITLE.equals(obtainTitleFrom(savedConfigOptForOtherUser.get().getTitle(), SAVED_CENTRE_NAME))) {
            // link-configs can not be shared anywhere neither from base user nor from base/non-base user that gave its uuid as part of sharing process
            return left(failure(LINK_CONFIG_COULD_NOT_BE_SHARED));
        }
        return right(savedConfigOptForOtherUser.get());
    }

    /// Implements the first-time loading of a configuration into `inherited from base / shared`.
    ///
    private static T2<Optional<String>, Boolean> firstTimeLoadingFrom(
        final EntityCentreConfig upstreamConfig,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder,
        final ICentreConfigSharingModel sharingModel
    ) {
        final String configUuid = upstreamConfig.getConfigUuid();
        final User upstreamConfigCreator = upstreamConfig.getOwner();
        final var preliminarySaveAsName = obtainTitleFrom(upstreamConfig.getTitle(), SAVED_CENTRE_NAME);
        final Optional<String> actualSaveAsName;
        if (upstreamConfigCreator.isBase() && areEqual(upstreamConfigCreator, user.getBasedOnUser() /*id-only-proxy*/)) {
            // we have base => basedOn relationship between current user and the creator of savedConfig;
            // we now know the actualSaveAsName from which the configuration should be updated;
            // CentreUpdater.updateCentre and .updateDifferences method should take care of that process;
            // at least FRESH config should be prepared -- making it preferred requires existence
            actualSaveAsName = of(preliminarySaveAsName);
            updateCentre(user, miType, FRESH_CENTRE_NAME, actualSaveAsName, webUiConfig, companionFinder);
            return t2(actualSaveAsName, false);
        } else {
            // if current user does not have access to shared configuration then sharing process should be prevented
            sharingModel.isSharedWith(configUuid, user).ifFailure(Result::throwRuntime);
            // current user gets uuid as part of sharing process from other base/non-base user;
            // need to determine non-conflicting name for current user from preliminarySaveAsName
            actualSaveAsName = of(determineNonConflictingName(preliminarySaveAsName, -1, user, miType, companionFinder));
            final Function<String, Function<Boolean, Function<String, Consumer<Optional<String>>>>> createInheritedFromShared = surrogateName -> runAutomatically -> newDescription -> uuid -> saveNewEntityCentreManager(
                upstreamConfig.getConfigBody(),
                miType,
                user,
                NAME_OF.apply(surrogateName).apply(actualSaveAsName),
                newDescription,
                companionFinder,
                ecc -> uuid.map(ecc::setConfigUuid).orElse(ecc).setRunAutomatically(runAutomatically)
            );
            // Need to retrieve FRESH config to get 'desc', because only FRESH centres store descriptions.
            // This config must be present, otherwise savedConfigForOtherUser would not exist.
            final var freshConfigForCreator = findConfigOptByUuid(
                configUuid,
                upstreamConfigCreator,
                miType,
                FRESH_CENTRE_NAME,
                companionFinder
            ).get();
            createInheritedFromShared.apply(FRESH_CENTRE_NAME).apply(freshConfigForCreator.isRunAutomatically()).apply(freshConfigForCreator.getDesc()).accept(of(configUuid)); // update (FRESH only) with upstream description and configUuid during creation
            createInheritedFromShared.apply(SAVED_CENTRE_NAME).apply(false).apply(null).accept(empty());
            return t2(actualSaveAsName, true);
        }
    }

    /// Determines the name of a configuration inherited from the shared one.
    /// Typically, it is the same as `preliminaryName` if no configuration with this name exists.
    ///
    /// If a conflict occurs, suffix `(shared)` is added.
    /// If that still conflicts, numeric suffixes `(shared 1)` through `(shared 9)` are attempted.
    /// If no unique name can be generated, an error is thrown.
    ///
    private static String determineNonConflictingName(
        final String preliminaryName,
        final int index,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final ICompanionObjectFinder companionFinder
    ) {
        final String name;
        if (index > 9) {
            throw failure(format(COULD_NOT_LOAD_CONFLICTING_SHARED_CONFIGURATION, preliminaryName));
        } else {
            name = preliminaryName + (index == -1 ? "" : format(CONFLICTING_TITLE_SUFFIX, index == 0 ? "" : " " + index));
        }
        return findConfigOpt(miType, user, NAME_OF.apply(FRESH_CENTRE_NAME).apply(of(name)), companionFinder, FETCH_CONFIG)
            .map(conflictingConfig -> determineNonConflictingName(preliminaryName, index + 1, user, miType, companionFinder))
            .orElse(name);
    }

    /// Updates a configuration already loaded by the `user` with the concrete `configUuid`
    /// from its upstream configuration, if it is inherited.
    ///
    private static T2<Optional<String>, Boolean> updateFromUpstream(
        final String configUuid,
        final Optional<String> saveAsName,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder,
        final ICentreConfigSharingModel sharingModel
    ) {
        // look for config creator
        final var savedConfigOpt = findConfigOptByUuid(configUuid, miType, SAVED_CENTRE_NAME, companionFinder);
        if (savedConfigOpt.isPresent()) {
            // the creator is current user or other
            final EntityCentreConfig savedConfig = savedConfigOpt.get();
            final User savedConfigCreator = savedConfig.getOwner();
            if (!areEqual(savedConfigCreator, user)) {
                // current user didn't create this config -> it is inherited and needs updating
                if (savedConfigCreator.isBase() && areEqual(savedConfigCreator, user.getBasedOnUser() /*id-only-proxy*/)) {
                    // Inherited from base.
                    // Unsaved changes are kept, in which case only SAVED is renewed.
                    // Its preferredness is restored as it was, and loading by uuid makes it preferred afterwards.
                    renewInheritedFromBase(user, miType, saveAsName, true, webUiConfig, companionFinder);
                } else {
                    if (sharingModel.isSharedWith(configUuid, user).isSuccessful()) {
                        // inherited from shared
                        updateInheritedFromShared(
                            savedConfig,
                            miType,
                            saveAsName,
                            user,
                            companionFinder,
                            of(() -> isCentreChanged(saveAsName, user, miType, webUiConfig, companionFinder))
                        );
                        return t2(of(obtainTitleFrom(savedConfig.getTitle(), SAVED_CENTRE_NAME)), true);
                    } // already loaded inherited from shared config was made unshared; the inherited from shared configuration now acts like own save-as configuration
                }
            } // if the current user is creator then no 'updating from upstream' is needed -- it is own save-as
        } // else, there are no creator for this config; it means that it was shared / based but original config deleted; the inherited from shared / base configuration acts like own save-as configuration
        return t2(saveAsName, false);
    }

    /// Prepares FRESH / SAVED link configurations if they have not been created yet.
    /// Returns a pair containing the resulting `saveAsName` and `configUuid`.
    ///
    private static T2<Optional<String>, Optional<String>> prepareLinkConfigInfrastructure(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        // 'link' configuration loading is not limited only to first time loading;
        // user can paste 'link' configuration URI into current app context;
        // usually it will look like default config URI (no uuid) with appended params;
        // however it is possible for user (or programmatically) to append params to save-as/link/inherited configuration that has uuid;
        // in that case it still should act as applying those params against empty configuration on 'link' configuration infrastructure
        final Optional<String> actualSaveAsName = of(LINK_CONFIG_TITLE); // 'link' configuration should saveAsName
        // ensure that FRESH link centre is present (creates automatically without configUuid if not)
        updateCentre(user, miType, FRESH_CENTRE_NAME, actualSaveAsName, webUiConfig, companionFinder);
        // create configUuids there if not yet present
        final var freshConfigOpt = findConfigOpt(
            miType,
            user,
            NAME_OF.apply(FRESH_CENTRE_NAME).apply(actualSaveAsName),
            companionFinder,
            FETCH_CONFIG_AND_INSTRUMENT.with("configUuid")
        );
        if (freshConfigOpt.isEmpty()) {
            throw failure(LINK_CONFIG_COULD_NOT_BE_LOADED); // this should never happen, but just in case return a little bit more meaningful message
        } else if (freshConfigOpt.get().getConfigUuid() == null) {
            // if FRESH config does not have uuid yet then it was created just recently;
            // so create SAVED config first;
            updateCentre(user, miType, SAVED_CENTRE_NAME, actualSaveAsName, webUiConfig, companionFinder);
            // and update both with newly generated config uuid
            final String newConfigUuid = randomUUID().toString();
            final EntityCentreConfigCo co$EntityCentreConfig = companionFinder.find(EntityCentreConfig.class);
            co$EntityCentreConfig.saveWithRetry(freshConfigOpt.get().setConfigUuid(newConfigUuid));
            findConfigOpt(
                miType,
                user,
                NAME_OF.apply(SAVED_CENTRE_NAME).apply(actualSaveAsName),
                companionFinder,
                FETCH_CONFIG_AND_INSTRUMENT.with("configUuid")
            )
                .ifPresent(savedConfig -> co$EntityCentreConfig.saveWithRetry(savedConfig.setConfigUuid(newConfigUuid)));
            return t2(actualSaveAsName, of(newConfigUuid));
        } else {
            return t2(actualSaveAsName, of(freshConfigOpt.get().getConfigUuid()));
        }
    }

    /// Determines whether the FRESH configuration has been modified compared to the SAVED one.
    ///
    private static boolean isCentreChanged(
        final Optional<String> actualSaveAsName,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        return isFreshCentreChanged(
            updateCentre(user, miType, FRESH_CENTRE_NAME, actualSaveAsName, webUiConfig, companionFinder),
            updateCentre(user, miType, SAVED_CENTRE_NAME, actualSaveAsName, webUiConfig, companionFinder)
        );
    }

    /// Handles `POST` requests triggered by the `tg-selection-criteria.validate()` method.
    ///
    @Post
    @Override
    public Representation post(final Representation envelope) {
        return handleUndesiredExceptions(getResponse(), () -> {
            final Optional<String> saveAsName = extractSaveAsName(getRequest());
            miType = centre.getMenuItemType();
            user = userProvider.getUser();
            final Map<String, Object> modifiedPropertiesHolder = restoreModifiedPropertiesHolderFrom(envelope, restUtil);
            final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> appliedCriteriaEntity =
                createCriteriaEntityWithoutConflicts(
                    modifiedPropertiesHolder,
                    companionFinder,
                    critGenerator,
                    miType,
                    saveAsName,
                    user,
                    webUiConfig,
                    sharingModel
                );
            final ICentreDomainTreeManagerAndEnhancer updatedFreshCentre = appliedCriteriaEntity.getCentreDomainTreeMangerAndEnhancer();
            final var customObject = createCriteriaMetaValuesCustomObject(
                createCriteriaMetaValues(updatedFreshCentre, getEntityType(miType)),
                appliedCriteriaEntity.centreDirtyCalculator().apply(saveAsName).apply(() -> updatedFreshCentre),
                createCriteriaIndication(
                    (String) modifiedPropertiesHolder.get(PREVIOUSLY_RUN_DIFF_STRING_KEY),
                    updatedFreshCentre,
                    miType,
                    saveAsName,
                    user,
                    companionFinder,
                    webUiConfig
                )
            );
            customObject.put(VALIDATION_COUNTER, modifiedPropertiesHolder.get(VALIDATION_COUNTER));
            return restUtil.rawListJsonRepresentation(appliedCriteriaEntity, customObject);
        }, restUtil);
    }

    public static Representation createCriteriaRetrievalEnvelope(
            final ICentreDomainTreeManagerAndEnhancer updatedFreshCentre,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Optional<String> saveAsName,
            final User user,
            final RestServerUtil restUtil,
            final ICompanionObjectFinder companionFinder,
            final ICriteriaGenerator critGenerator,
            final String saveAsDesc,
            final Optional<String> configUuid,
            final IWebUiConfig webUiConfig,
            final ICentreConfigSharingModel sharingModel)
    {
        final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> appliedCriteriaEntity =
            createCriteriaValidationPrototype(
                miType,
                saveAsName,
                updatedFreshCentre,
                companionFinder,
                critGenerator,
                -1L,
                user,
                webUiConfig,
                sharingModel
            );
        return restUtil.rawListJsonRepresentation(
            appliedCriteriaEntity,
            createCriteriaMetaValuesCustomObjectWithSaveAsInfo(
                createCriteriaMetaValues(updatedFreshCentre, getEntityType(miType)),
                appliedCriteriaEntity.centreDirtyCalculator().apply(saveAsName).apply(() -> updatedFreshCentre),
                of(saveAsName),
                of(configUuid),
                of(appliedCriteriaEntity.centreRunAutomatically(saveAsName)), // in case if configuration is runAutomatically perform client-side auto-running (first time loading, changing browser's URI e.g by tapping Back / Forward buttons)
                of(ofNullable(saveAsDesc)),
                empty(),
                of(updatedFreshCentre.getPreferredView()),
                user,
                of(appliedCriteriaEntity.shareError())
            )
        );
    }

    public static Representation createCriteriaDiscardEnvelope(
            final ICentreDomainTreeManagerAndEnhancer updatedFreshCentre,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Optional<String> saveAsName,
            final User user,
            final RestServerUtil restUtil,
            final ICompanionObjectFinder companionFinder,
            final ICriteriaGenerator critGenerator,
            final CriteriaIndication criteriaIndication,
            final Optional<Optional<String>> saveAsDesc,
            final IWebUiConfig webUiConfig,
            final ICentreConfigSharingModel sharingModel)
    {
        final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ? extends IEntityDao<AbstractEntity<?>>> appliedCriteriaEntity =
            createCriteriaValidationPrototype(
                miType,
                saveAsName,
                updatedFreshCentre,
                companionFinder,
                critGenerator,
                -1L,
                user,
                webUiConfig,
                sharingModel
            );
        return restUtil.rawListJsonRepresentation(
                appliedCriteriaEntity,
                createCriteriaMetaValuesCustomObjectWithSaveAsInfo(
                        createCriteriaMetaValues(updatedFreshCentre, getEntityType(miType)),
                        // If not [default, link, inherited], then it is own save-as.
                        // After discarding it is never changed, so checking of isFreshCentreChanged is not needed.
                        isDefaultOrLink(saveAsName) || isInherited(
                            saveAsName,
                            () -> loadableConfigurations(user, miType, companionFinder, sharingModel).apply(of(saveAsName)).stream()
                        ),
                        of(saveAsName),
                        empty(),
                        of(false), // even though configuration can be runAutomatically, do not perform auto-running on Discard action
                        saveAsDesc,
                        of(criteriaIndication),
                        of(updatedFreshCentre.getPreferredView()),
                        user,
                        empty() // no need to update shareError on discarding
                )
        );
    }

    /// Creates the indication of the selection criteria: STALE, CHANGED or NONE.
    ///
    /// STALE compares `freshCentre` with the PREVIOUSLY_RUN centre.
    /// The centre is restored from `previouslyRunDiffString`, which the client keeps.
    /// If the centre has not been run in the client, `previouslyRunDiffString` is `null`, and there is no indication.
    ///
    public static <T extends AbstractEntity<?>, M extends EnhancedCentreEntityQueryCriteria<T, ? extends IEntityDao<T>>> CriteriaIndication createCriteriaIndication(
            final String previouslyRunDiffString,
            final ICentreDomainTreeManagerAndEnhancer freshCentre,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Optional<String> saveAsName,
            final User user,
            final ICompanionObjectFinder companionFinder,
            final IWebUiConfig webUiConfig) {
        if (previouslyRunDiffString != null) {
            // When changing centre we can change selection criteria and mnemonics, but also columns sorting, order, visibility and width / grow factors.
            // From end-user perspective it is only relevant to 'know' whether selection criteria change was not applied against currently visible result-set.
            // Thus need to only compare 'firstTick's (criteria data only) of centre managers.
            // Please be careful when adding some new contracts to 'firstTick' not to violate this premise (see selectionCriteriaEquals method).
            final var isCriteriaStale = !restorePreviouslyRunCentre(previouslyRunDiffString, miType, webUiConfig, companionFinder)
                .getFirstTick()
                .selectionCriteriaEquals(freshCentre.getFirstTick());
            return isCriteriaStale ? STALE : createChangedCriteriaIndication(
                freshCentre,
                updateCentre(user, miType, SAVED_CENTRE_NAME, saveAsName, webUiConfig, companionFinder)
            );
        }
        return NONE;
    }

    public static CriteriaIndication createChangedCriteriaIndication(final ICentreDomainTreeManagerAndEnhancer freshCentre, final ICentreDomainTreeManagerAndEnhancer savedCentre) {
        return !savedCentre.getFirstTick().selectionCriteriaEquals(freshCentre.getFirstTick()) ? CHANGED : NONE;
    }

    /// Authorises criteria entity on data reading for the whole centre and for individual guarded criteria with non-empty values.
    ///
    /// Reading for the whole centre is authorised by the access token of its main menu item, if the centre has one, see [TokenUtils#authoriseCentreReading].
    ///
    public static Result authoriseCriteriaEntity(
        final EnhancedCentreEntityQueryCriteria<?, ?> criteriaEntity,
        final IAuthorisationModel authorisationModel,
        final ISecurityTokenProvider securityTokenProvider
    ) {
        final var miType = criteriaEntity.miType();
        final var centreAuthorisationResult = authoriseCentreReading(of(miType), getEntityType(miType), authorisationModel, securityTokenProvider);
        return centreAuthorisationResult.isSuccessful()
               ? authoriseCriteria(criteriaEntity.queryProperties.get(), authorisationModel, securityTokenProvider)
               : centreAuthorisationResult;
    }

    /// Validates Entity Centre criteria entity prior running, including crit-only single prototype validation and authorisation.
    ///
    public static Result validateCriteriaBeforeRunning(
        final EnhancedCentreEntityQueryCriteria<?, ?> criteriaEntity,
        final IAuthorisationModel authorisationModel,
        final ISecurityTokenProvider securityTokenProvider
    ) {
        final Result validationResult = criteriaEntity.isValid();
        if (!validationResult.isSuccessful()) {
            return validationResult;
        }

        final Result authorisationResult = authoriseCriteriaEntity(criteriaEntity, authorisationModel, securityTokenProvider);
        if (!authorisationResult.isSuccessful()) {
            return authorisationResult;
        }
        return successful();
    }

    /// Handles `PUT` requests triggered by the `tg-selection-criteria.run()` method.
    ///
    @SuppressWarnings("unchecked")
    @Put
    @Override
    public Representation put(final Representation envelope) {
        return handleUndesiredExceptions(getResponse(), () -> {
            LOGGER.debug("CRITERIA_RESOURCE: run started.");
            final Optional<String> saveAsName = extractSaveAsName(getRequest());
            user = userProvider.getUser();
            miType = centre.getMenuItemType();

            // obtain lock for current user and miType of the centre (disregard saveAsName as it is unlikely that self-concurrent running will occur for different configurations of the same centre)
            final Lock lock = locks.computeIfAbsent(t2(user, miType), t2 -> new ReentrantLock()); // create Lock if not yet present; atomic action
            final boolean lockAcquired = tryLocking(lock);
            if (!lockAcquired) {
                LOGGER.info("The lock could not be acquired for [%s] seconds. Let's continue concurrent running of the [%s] centre and user [%s].".formatted(RUNNING_LOCK_TIMEOUT, miType.getSimpleName(), user));
            }

            try {
                final CentreContextHolder centreContextHolder = restoreCentreContextHolder(envelope, restUtil);
                final Map<String, Object> customObject = new LinkedHashMap<>(centreContextHolder.getCustomObject());

                final boolean isRunning = isRunning(customObject);

                final ICentreDomainTreeManagerAndEnhancer updatedFreshCentre;
                final EnhancedCentreEntityQueryCriteria<?, ?> freshCentreAppliedCriteriaEntity;

                if (isRunning) {
                    if (isAutoRunning(customObject) && isDefault(saveAsName) && ofNullable(webUiConfig.getCentres().get(miType)).map(EntityCentre::isRunAutomaticallyAndNotAllowCustomised).orElse(false)) { // do not clear criteria in case where user explicitly changed runAutomatically from false (Centre DSL value) to true in Configure dialog or if ALLOW_CUSTOMISED option was used
                        // clear current 'default' surrogate centres -- this is to make them empty before auto-running; saved configurations will not be touched
                        final var previousFreshCentre = updateCentre(
                            user,
                            miType,
                            FRESH_CENTRE_NAME,
                            saveAsName,
                            webUiConfig,
                            companionFinder
                        );
                        final ICentreDomainTreeManagerAndEnhancer defaultCentre = getDefaultCentre(miType, webUiConfig);

                        // create empty differences object ...
                        final Map<String, Object> diff = createEmptyDifferences();
                        // ... and fill it in with non-intrusive changes from second tick (compare previousFreshCentre with empty default centre)
                        extendDiffsWithNonIntrusiveDifferences(diff, previousFreshCentre.getSecondTick(), defaultCentre.getSecondTick(), centre.getEntityType());

                        // clear 'saved' surrogate centre; 'fresh' one requires special treatment
                        removeCentres(user, miType, saveAsName, companionFinder, SAVED_CENTRE_NAME);
                        // it is necessary to make change to the 'fresh' centre as atomic as possible (i.e. not captureDiffs + remove + createNew + applyDiffs + commit, but instead captureDiffsObject + commit)
                        // this is necessary because self-concurrent running for the same user is possible
                        // commit newly constructed diff object into 'fresh' configuration and apply it against 'defaultCentre'
                        // auto-running of default configuration is in progress -- restore runAutomatically as true
                        updatedFreshCentre = commitCentreDiffWithoutConflicts(
                            user,
                            miType,
                            FRESH_CENTRE_NAME,
                            saveAsName,
                            defaultCentre,
                            diff,
                            null /* newDesc */,
                            companionFinder,
                            ecc -> ecc.setRunAutomatically(true)
                        );

                        freshCentreAppliedCriteriaEntity = createCriteriaValidationPrototype(
                            miType,
                            saveAsName,
                            updatedFreshCentre,
                            companionFinder,
                            critGenerator,
                            -1L,
                            user,
                            webUiConfig,
                            sharingModel
                        );
                    } else {
                        freshCentreAppliedCriteriaEntity = createCriteriaEntityWithoutConflicts(
                            centreContextHolder.getModifHolder(),
                            companionFinder,
                            critGenerator,
                            miType,
                            saveAsName,
                            user,
                            webUiConfig,
                            sharingModel
                        );
                        updatedFreshCentre = freshCentreAppliedCriteriaEntity.getCentreDomainTreeMangerAndEnhancer();
                    }

                    // There is a need to validate criteria entity with the check for 'required' properties. If it is not successful -- immediately return result without query running, fresh centre persistence, data generation etc.
                    final Result validationResult = freshCentreAppliedCriteriaEntity.isValid();
                    if (!validationResult.isSuccessful()) {
                        LOGGER.debug("CRITERIA_RESOURCE: run finished (validation failed).");
                        final var criteriaIndication = createCriteriaIndication(
                            (String) customObject.get(PREVIOUSLY_RUN_DIFF_STRING_KEY),
                            updatedFreshCentre,
                            miType,
                            saveAsName,
                            user,
                            companionFinder,
                            webUiConfig
                        );
                        return restUtil.rawListJsonRepresentation(freshCentreAppliedCriteriaEntity, updateResultantCustomObject(freshCentreAppliedCriteriaEntity.centreDirtyCalculator(), miType, saveAsName, updatedFreshCentre, new LinkedHashMap<>(), of(criteriaIndication)));
                    }

                    final var authorisationResult = authoriseCriteriaEntity(
                        freshCentreAppliedCriteriaEntity,
                        authorisationModel,
                        securityTokenProvider
                    );
                    if (!authorisationResult.isSuccessful()) {
                        LOGGER.debug("CRITERIA_RESOURCE: run failed (authorisation validation failed).");
                        final var criteriaIndication = createCriteriaIndication(
                            (String) customObject.get(PREVIOUSLY_RUN_DIFF_STRING_KEY),
                            updatedFreshCentre,
                            miType,
                            saveAsName,
                            user,
                            companionFinder,
                            webUiConfig
                        );
                        return restUtil.resultJSONRepresentation(
                            authorisationResult.copyWith(List.of(
                                freshCentreAppliedCriteriaEntity,
                                updateResultantCustomObject(freshCentreAppliedCriteriaEntity.centreDirtyCalculator(), miType, saveAsName, updatedFreshCentre, new LinkedHashMap<>(), of(criteriaIndication))
                            ))
                        );
                    }
                } else {
                    updatedFreshCentre = null;
                    freshCentreAppliedCriteriaEntity = null;
                }

                // A run generates data, if the centre has a generator.
                final boolean createdByConstraintShouldOccur = centre.getGeneratorTypes().isPresent();
                final boolean generationShouldOccur = isRunning && createdByConstraintShouldOccur;
                if (generationShouldOccur) {
                    // obtain the type for entities to be generated
                    final Class<? extends AbstractEntity<?>> generatorEntityType = (Class<? extends AbstractEntity<?>>) centre.getGeneratorTypes().get().getKey();

                    // create and execute a generator instance
                    final var generator = centre.createGeneratorInstance(centre.getGeneratorTypes().get().getValue());
                    final Map<String, Optional<?>> params = freshCentreAppliedCriteriaEntity.nonProxiedProperties().collect(toLinkedHashMap(
                            (final MetaProperty<?> mp) -> mp.getName(),
                            (final MetaProperty<?> mp) -> ofNullable(mp.getValue())));
                    params.putAll(freshCentreAppliedCriteriaEntity.getParameters().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, entry -> Optional.ofNullable(entry.getValue()))));
                    if (shouldForceRegeneration(customObject)) {
                        params.put(FORCE_REGENERATION_KEY, of(true));
                    }
                    final Result generationResult = generator.gen(generatorEntityType, params);
                    // if the data generation was unsuccessful based on the returned Result value then stop any further logic and return the obtained result
                    // otherwise, proceed with the request handling further to actually query the data
                    // in most cases, the generated and queried data would be represented by the same entity and, thus, the final query needs to be enhanced with user related filtering by property 'createdBy'
                    if (!generationResult.isSuccessful()) {
                        LOGGER.debug("CRITERIA_RESOURCE: run finished (generation failed).");
                        final var criteriaIndication = createCriteriaIndication(
                            (String) customObject.get(PREVIOUSLY_RUN_DIFF_STRING_KEY),
                            updatedFreshCentre,
                            miType,
                            saveAsName,
                            user,
                            companionFinder,
                            webUiConfig
                        );
                        final Result result = generationResult.copyWith(List.of(freshCentreAppliedCriteriaEntity, updateResultantCustomObject(freshCentreAppliedCriteriaEntity.centreDirtyCalculator(), miType, saveAsName, updatedFreshCentre, new LinkedHashMap<>(), of(criteriaIndication))));
                        return restUtil.resultJSONRepresentation(result);
                    }
                }

                // The client keeps the PREVIOUSLY_RUN centre of its last run as a diff string.
                // Run creates the diff string from FRESH centre, and refresh / navigate take it from the client.
                // Refresh / navigate fail with a message for the user if the client has not sent it.
                final var previouslyRunDiffString = isRunning
                    ? createPreviouslyRunDiffString(updatedFreshCentre, miType, webUiConfig)
                    : (String) customObject.get(PREVIOUSLY_RUN_DIFF_STRING_KEY);
                final var previouslyRunCentre = restorePreviouslyRunCentre(previouslyRunDiffString, miType, webUiConfig, companionFinder);
                final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ?> previouslyRunCriteriaEntity = createCriteriaValidationPrototype(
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
                // The diff string is kept in the criteria entity, so that the housekeeping of dynamic columns can adjust it.
                previouslyRunCriteriaEntity.setPreviouslyRunDiffString(previouslyRunDiffString);
                // Performs criteria validation and authorisation on centre refresh / navigate.
                // Validation is needed because the criteria come from the client.
                // Authorisation is needed if the user changed token role association between run and refresh actions.
                if (!isRunning) {
                    final var validationAndAuthorisationResult = validateCriteriaBeforeRunning(
                        previouslyRunCriteriaEntity,
                        authorisationModel,
                        securityTokenProvider
                    );
                    if (!validationAndAuthorisationResult.isSuccessful()) {
                        LOGGER.debug("CRITERIA_RESOURCE: refresh failed (validation or authorisation failed).");
                        // The client does not bind the returned criteria entity to the selection criteria view.
                        // It is the last run, which may differ from the criteria on screen.
                        // See `tg-selection-criteria-behavior._postRunDefault`.
                        return restUtil.resultJSONRepresentation(
                            validationAndAuthorisationResult.copyWith(List.of(
                                previouslyRunCriteriaEntity,
                                updateResultantCustomObject(previouslyRunCriteriaEntity.centreDirtyCalculator(), miType, saveAsName, previouslyRunCentre, new LinkedHashMap<>(), empty()))
                            )
                        );
                    }
                }
                final Pair<Map<String, Object>, List<AbstractEntity<?>>> pair = createCriteriaMetaValuesCustomObjectWithResult(
                    customObject,
                    complementCriteriaEntityBeforeRunning( // complements previouslyRunCriteriaEntity instance
                        previouslyRunCriteriaEntity,
                        webUiConfig,
                        companionFinder,
                        user,
                        critGenerator,
                        entityFactory,
                        centreContextHolder,
                        sharingModel
                    )
                );
                if (isRunning) {
                    final var updatedSavedCentre = updateCentre(user, miType, SAVED_CENTRE_NAME, saveAsName, webUiConfig, companionFinder);
                    final var changedCriteriaIndication = createChangedCriteriaIndication(updatedFreshCentre, updatedSavedCentre);
                    updateResultantCustomObject(previouslyRunCriteriaEntity.centreDirtyCalculatorWithSavedSupplier().apply(() -> updatedSavedCentre), miType, saveAsName, previouslyRunCentre, pair.getKey(), of(changedCriteriaIndication));
                }

                // Running the rendering customiser for result set of entities.
                pair.getKey().put("renderingHints", createRenderingHints(pair.getValue()));

                // Apply primary and secondary action selectors
                pair.getKey().putAll(linkedMapOf(createPrimaryActionIndicesForCentre(pair.getValue(), centre)));
                pair.getKey().putAll(linkedMapOf(createSecondaryActionIndicesForCentre(pair.getValue(), centre)));
                pair.getKey().putAll(linkedMapOf(createPropertyActionIndicesForCentre(pair.getValue(), centre)));

                // Build dynamic properties object
                final List<Pair<ResultSetProp<AbstractEntity<?>>, Optional<CentreContext<AbstractEntity<?>, ?>>>> resPropsWithContext = getDynamicResultProperties(
                        centre,
                        webUiConfig,
                        companionFinder,
                        user,
                        critGenerator,
                        entityFactory,
                        centreContextHolder,
                        previouslyRunCriteriaEntity,
                        sharingModel);

                pair.getKey().put("dynamicColumns", createDynamicProperties(
                    resPropsWithContext,
                    previouslyRunCentre.getSecondTick(),
                    centre.getEntityType(),
                    previouslyRunCriteriaEntity
                ));
                // The diff string is returned after the housekeeping of dynamic columns, which may have adjusted it.
                // The client keeps it for its next refresh / navigate and actions.
                pair.getKey().put(PREVIOUSLY_RUN_DIFF_STRING, previouslyRunCriteriaEntity.previouslyRunDiffString());

                Stream<AbstractEntity<?>> processedEntities = enhanceResultEntitiesWithCustomPropertyValues(
                        centre,
                        centre.getCustomPropertiesDefinitions(),
                        centre.getCustomPropertiesAsignmentHandler(),
                        pair.getValue().stream());

                //Enhance entities with values defined with consumer in each dynamic property.
                processedEntities = enhanceResultEntitiesWithDynamicPropertyValues(processedEntities, resPropsWithContext);
                //Enhance rendering hints with styles for each dynamic column.
                processedEntities = enhanceResultEntitiesWithDynamicPropertyRenderingHints(processedEntities, resPropsWithContext, (List) pair.getKey().get("renderingHints"));

                final var list = new ArrayList<Object>();
                list.add(isRunning ? previouslyRunCriteriaEntity : null);
                list.add(pair.getKey());

                // TODO It looks like adding values directly to the list outside the map object leads to proper type/serialiser correspondence
                // FIXME Need to investigate why this is the case.
                processedEntities.forEach(list::add);

                // NOTE: the following line can be the example how 'criteria running' server errors manifest to the client application
                // throw new IllegalStateException("Illegal state during criteria running.");
                LOGGER.debug("CRITERIA_RESOURCE: run finished.");
                return restUtil.rawListJsonRepresentation(list.toArray());
            } finally {
                if (lockAcquired) {
                    // it is necessary to unlock Lock in finally block (exceptions will be handled properly then)
                    lock.unlock();
                }
            }
        }, restUtil);
    }

    /// A method to try acquiring a lock for running a centre.
    /// It should not throw any exceptions, but simply return `true` if the lock was acquired or `false` otherwise.
    /// Attempts to acquire a lock for running a centre.
    /// Does not throw exceptions.
    ///
    /// @return `true` if the lock was successfully acquired, or `false` otherwise.
    ///
    private boolean tryLocking(final Lock lock) {
        try {
            // Attempt to acquire an exclusive lock for running an `miType` centre for the current user.
            // Wait up to RUNNING_LOCK_TIMEOUT seconds to obtain the lock.
            return lock.tryLock(RUNNING_LOCK_TIMEOUT, SECONDS);
        } catch (final Exception ex) {
            // Any exceptions that occur during lock acquisition are ignored to allow concurrent execution (as was the case before the locking mechanism was introduced).
            // In the future, exceptions may be handled differently, for example, by aborting the entire request.
            LOGGER.warn(() -> "Thread was an exception during the lock acquisition. But let's continue concurrent running of the [%s] centre and user [%s].".formatted(miType.getSimpleName(), user), ex);
        }
        return false;
    }

    /// Calculates rendering hints for the given `entities`.
    ///
    private List<Object> createRenderingHints(final List<AbstractEntity<?>> entities) {
        final Optional<IRenderingCustomiser<?>> renderingCustomiser = centre.getRenderingCustomiser();
        if (renderingCustomiser.isPresent()) {
            final IRenderingCustomiser<?> renderer = renderingCustomiser.get();
            final List<Object> renderingHints = new ArrayList<>();
            for (final AbstractEntity<?> entity : entities) {
                // Each entity must have a corresponding map of rendering hints, even if the map is empty.
                // This is because the association with rendering hints is index-based and depends on the order of entities.
                // Being defensive ensures that, if a rendering customiser returns an empty optional (i.e. no map at all), the code still behaves correctly.
                renderer.getCustomRenderingFor(entity).ifPresentOrElse(renderingHints::add, () -> renderingHints.add(Collections.emptyMap()));
            }
            return renderingHints;
        } else {
            return new ArrayList<>();
        }
    }

    public static Stream<AbstractEntity<?>> enhanceResultEntitiesWithDynamicPropertyValues(
            final Stream<AbstractEntity<?>> stream,
            final List<Pair<ResultSetProp<AbstractEntity<?>>, Optional<CentreContext<AbstractEntity<?>, ?>>>> resPropsWithContext)
    {
        return stream.map(entity -> {
            resPropsWithContext.forEach(resPropWithContext -> {
                resPropWithContext.getKey().entityPreProcessor.get().accept(entity, resPropWithContext.getValue());
            });
            return entity;
        });
    }

    private Stream<AbstractEntity<?>> enhanceResultEntitiesWithDynamicPropertyRenderingHints(
            final Stream<AbstractEntity<?>> stream, List<Pair<ResultSetProp<AbstractEntity<?>>, Optional<CentreContext<AbstractEntity<?>, ?>>>> resPropsWithContext,
            final List<Object> renderingHints)
    {
        final AtomicInteger entityCount = new AtomicInteger(0);
        return stream.map(entity -> {
            final int idx = entityCount.getAndIncrement();
            final Object entityRendHints;
            if (renderingHints.size() <= idx) {
                entityRendHints = new HashMap<String, Object>();
                renderingHints.add(entityRendHints);
            } else {
                entityRendHints = renderingHints.get(idx);
            }
            if (entityRendHints instanceof Map) {
                resPropsWithContext.forEach(resPropWithContext -> {
                    resPropWithContext.getKey().renderingHintsProvider.ifPresent(hintProvider -> {
                        ((Map)entityRendHints).putAll(hintProvider.apply(entity, resPropWithContext.getValue()));
                    });
                });
            }
            return entity;
        });
    }

    public static List<Pair<ResultSetProp<AbstractEntity<?>>, Optional<CentreContext<AbstractEntity<?>, ?>>>> getDynamicResultProperties(
            final EntityCentre<AbstractEntity<?>> centre,
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder,
            final User user,
            final ICriteriaGenerator critGenerator,
            final EntityFactory entityFactory,
            final CentreContextHolder centreContextHolder,
            final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ?> criteriaEntity,
            final ICentreConfigSharingModel sharingModel)
    {
        final List<Pair<ResultSetProp<AbstractEntity<?>>, Optional<CentreContext<AbstractEntity<?>, ?>>>> resList = new ArrayList<>();
        centre.getDynamicProperties().forEach(resProp -> {
            resProp.dynamicColBuilderType.ifPresent(propDefinerClass -> {
                final Optional<CentreContext<AbstractEntity<?>, ?>> optionalCentreContext = CentreResourceUtils.createCentreContext(
                        true, // full context, fully-fledged restoration. This means that IQueryEnhancer descendants (centre query enhancers) could use IContextDecomposer for context decomposition on deep levels.
                        webUiConfig,
                        companionFinder,
                        user,
                        critGenerator,
                        entityFactory,
                        centreContextHolder,
                        criteriaEntity,
                        resProp.contextConfig,
                        null, /* chosenProperty is not applicable in queryEnhancer context */
                        sharingModel
                    );
                resList.add(new Pair<>(resProp, optionalCentreContext));
            });
        });
        return resList;
    }

    private Map<String, List<Map<String, Object>>> createDynamicProperties(
        final List<Pair<ResultSetProp<AbstractEntity<?>>, Optional<CentreContext<AbstractEntity<?>, ?>>>> resPropsWithContext,
        final IAddToResultTickManager secondTick,
        final Class<? extends AbstractEntity<?>> root,
        final EnhancedCentreEntityQueryCriteria<AbstractEntity<?>, ?> criteriaEntity
    ) {
        final Map<String, List<Map<String, Object>>> dynamicColumns = new LinkedHashMap<>();
        // Keys of dynamic columns whose width / growFactor was actually overridden by user and are present in result-set.
        final Set<String> usedDynamicKeys = new HashSet<>();
        resPropsWithContext.forEach(resPropWithContext -> {
            centre.getDynamicColumnBuilderFor(resPropWithContext.getKey())
                    .flatMap(dynColumnBuilder -> dynColumnBuilder.getColumnsConfig(resPropWithContext.getValue()))
                    .ifPresent(config -> {
                        final List<Map<String, Object>> built = config.build();
                        // Override default width / growFactor for each dynamic column from previously persisted values, if any.
                        // The per-column key is the group-property value - see DynamicColumn.DYN_COL_GROUP_PROP_VALUE.
                        built.forEach(col -> {
                            final Object groupPropValue = col.get(DYN_COL_GROUP_PROP_VALUE);
                            if (groupPropValue instanceof CharSequence) {
                                final String key = groupPropValue.toString();
                                final Optional<Integer> wOverride = secondTick.getDynamicWidth(root, key);
                                final Optional<Integer> gOverride = secondTick.getDynamicGrowFactor(root, key);
                                wOverride.ifPresent(w -> col.put(DYN_COL_WIDTH, w));
                                gOverride.ifPresent(g -> col.put(DYN_COL_GROW_FACTOR, g));
                                if (wOverride.isPresent() || gOverride.isPresent()) {
                                    usedDynamicKeys.add(key);
                                }
                            }
                        });
                        dynamicColumns.put(resPropWithContext.getKey().propName.get() + "Columns", built);
                    });
        });
        // Maintenance sweep: a single point at which we KNOW which dynamic columns are present and which are persisted overrides.
        // Triggered when at least one dynamic column was actually emitted in this run (regardless of any persisted overrides).
        // This is necessary to evict orphan entries — keys whose corresponding columns are no longer emitted.
        // Because their non-emission means they would never reach `usedDynamicKeys`.
        // Performance: `dynamicColumns` is empty when dynamic builder produced no output (or none is configured).
        // So for centres without any dynamic columns this method has identical cost to before.
        if (!dynamicColumns.isEmpty()) {
            refreshAndEvictDynamicEntries(
                secondTick,
                root,
                tickConsumer -> criteriaEntity.adjustCentreSilently(
                        centreManager -> tickConsumer.accept(centreManager.getSecondTick())
                ),
                usedDynamicKeys
            );
        }
        return dynamicColumns;
    }

    /// Refreshes the `lastSeen` millis for dynamic column keys used in the current emission.
    /// Discards any other persisted entries (width / growFactor / lastSeen) that have not been used recently.
    /// "Recently" means within [#DYNAMIC_ENTRY_EVICTION_DAYS] days.
    ///
    /// The bump is throttled: a used key is re-stamped only when its recorded `lastSeen` is missing or at least [#DYNAMIC_LAST_SEEN_BUMP_INTERVAL_MILLIS] old.
    /// An actively used key still never ages out in the tab or device that uses it — eviction requires strictly more than [#DYNAMIC_ENTRY_EVICTION_DAYS] whole days without a re-stamp, which cannot accumulate while the key keeps being used.
    /// At the same time, repeated runs / page navigations within the bump interval cost no persistence actions at all.
    /// Eviction also covers the "orphan override" case — a persisted entry whose corresponding column is no longer emitted.
    /// Day arithmetic uses Joda `Days.daysBetween` in [DateTimeZone#getDefault] time-zone.
    ///
    /// `silentTickAdjuster` receives a `Consumer<IAddToResultTickManager>` to apply silently across surrogate centres.
    /// Production wires it to `criteriaEntity::adjustCentreSilently`.
    /// So the mutation lands on `FRESH`, `SAVED` and the `PREVIOUSLY_RUN` diff string.
    /// Which entries are stale is judged from `secondTick`, which in production is the last run of the tab or device that sent the request.
    /// So a tab that has not run for more than [#DYNAMIC_ENTRY_EVICTION_DAYS] days may remove an entry that another tab or device still uses.
    /// There, the column then has its default width and grow factor.
    /// Tests can pass a lambda that captures invocations and/or applies the mutation directly to a single tick.
    /// Package-private for testability.
    ///
    static void refreshAndEvictDynamicEntries(
        final IAddToResultTickManager secondTick,
        final Class<? extends AbstractEntity<?>> root,
        final Consumer<Consumer<IAddToResultTickManager>> silentTickAdjuster,
        final Set<String> usedDynamicKeys
    ) {
        final var nowMillis = currentTimeMillis();
        final var now = new DateTime(nowMillis);
        final var widthsAndGrowFactors = secondTick.getDynamicWidthsAndGrowFactors();

        // Union of persisted dynamic keys.
        // A key may appear in only one of the three maps if previously partially evicted - we still collect it.
        final Set<String> persistedKeys = Stream.<Map<Pair<Class<?>, String>, ?>>of(
            widthsAndGrowFactors._1,
            widthsAndGrowFactors._2,
            secondTick.getDynamicLastSeenMap()
        )
            .flatMap(m -> m.keySet().stream())
            .filter(k -> root.equals(k.getKey()))
            .map(Pair::getValue)
            .collect(toCollection(LinkedHashSet::new));

        // A missing lastSeen is treated as a sentinel meaning "never recorded" and is left alone.
        // Only entries with an actual stale millis are evicted.
        final Set<String> staleKeys = persistedKeys.stream()
            .filter(key -> !usedDynamicKeys.contains(key))
            .filter(key -> secondTick.getDynamicLastSeen(root, key)
                .map(ls -> daysBetween(new DateTime(ls), now).getDays() > DYNAMIC_ENTRY_EVICTION_DAYS)
                .orElse(false)
            )
            .collect(toSet());

        // Bump only used keys whose lastSeen is missing (stamping heals legacy width-only entries) or old enough to matter.
        // Re-stamping on every emission would rewrite FRESH and SAVED on each run / page navigation.
        final Set<String> keysToBump = usedDynamicKeys.stream()
            .filter(key -> secondTick.getDynamicLastSeen(root, key)
                .map(ls -> nowMillis - ls >= DYNAMIC_LAST_SEEN_BUMP_INTERVAL_MILLIS)
                .orElse(true)
            )
            .collect(toSet());

        // Persist only when there is something to do: either a key to bump or a key to remove.
        // Scanning above is purely in-memory, so if there is "nothing to do" - means no persistent storage actions.
        if (!staleKeys.isEmpty() || !keysToBump.isEmpty()) {
            silentTickAdjuster.accept(tick -> {
                staleKeys.forEach(key -> tick.removeDynamicEntry(root, key));
                keysToBump.forEach(key -> tick.setDynamicLastSeen(root, key, nowMillis));
            });
        }
    }

    /// The resultant custom object contains key result information, such as:
    /// - `centreDirty` — indicates whether the SAVE button should be enabled
    /// - `metaValues` — bind to metaValues criteria editors
    /// - Information about whether the selection criteria is stale or changed (affects config button colour/tooltip)
    ///
    /// This method updates these details just before returning the custom object to the client.
    ///
    /// @param maybeCriteriaIndication optional [CriteriaIndication] for the currently loaded centre configuration and its result set;
    ///                                if present, it will be used to promote the 'Show selection criteria' button in EGI
    ///
    private static Map<String, Object> updateResultantCustomObject(
            final Function<Optional<String>, Function<Supplier<ICentreDomainTreeManagerAndEnhancer>, Boolean>> centreDirtyCalculator,
            final Class<? extends MiWithConfigurationSupport<?>> miType,
            final Optional<String> saveAsName,
            final ICentreDomainTreeManagerAndEnhancer updatedFreshCentre,
            final Map<String, Object> resultantCustomObject,
            final Optional<CriteriaIndication> maybeCriteriaIndication)
    {
        resultantCustomObject.put(CENTRE_DIRTY, centreDirtyCalculator.apply(saveAsName).apply(() -> updatedFreshCentre));
        resultantCustomObject.put(META_VALUES, createCriteriaMetaValues(updatedFreshCentre, getEntityType(miType)));

        // Resultant custom object contains information whether selection criteria is stale / changed (config button colour / tooltip).
        // Such information should be updated just before returning resultant custom object to the client.
        maybeCriteriaIndication.ifPresent(criteriaIndication -> resultantCustomObject.put(CRITERIA_INDICATION, criteriaIndication));

        return resultantCustomObject;
    }

    public static <T extends AbstractEntity<?>> Optional<Pair<IQueryEnhancer<T>, Optional<CentreContext<T, ?>>>> createQueryEnhancerAndContext(
            final IWebUiConfig webUiConfig,
            final ICompanionObjectFinder companionFinder,
            final User user,
            final ICriteriaGenerator critGenerator,
            final EntityFactory entityFactory,
            final CentreContextHolder centreContextHolder,
            final Optional<Pair<IQueryEnhancer<T>, Optional<CentreContextConfig>>> queryEnhancerConfig,
            final EnhancedCentreEntityQueryCriteria<T, ?> criteriaEntity,
            final ICentreConfigSharingModel sharingModel) {
        if (queryEnhancerConfig.isPresent()) {
            return Optional.of(new Pair<>(
                queryEnhancerConfig.get().getKey(),
                CentreResourceUtils.createCentreContext(
                    true, // full context, fully-fledged restoration. This means that IQueryEnhancer descendants (centre query enhancers) could use IContextDecomposer for context decomposition on deep levels.
                    webUiConfig,
                    companionFinder,
                    user,
                    critGenerator,
                    entityFactory,
                    centreContextHolder,
                    criteriaEntity,
                    queryEnhancerConfig.get().getValue(),
                    null, /* chosenProperty is not applicable in queryEnhancer context */
                    sharingModel
                )
            ));
        } else {
            return empty();
        }
    }

    /// Assigns values to the custom properties.
    ///
    public static Stream<AbstractEntity<?>> enhanceResultEntitiesWithCustomPropertyValues(
            final EntityCentre<AbstractEntity<?>> centre,
            final Optional<List<ResultSetProp<AbstractEntity<?>>>> propertiesDefinitions,
            final Optional<Class<? extends ICustomPropsAssignmentHandler>> customPropertiesAsignmentHandler,
            final Stream<AbstractEntity<?>> entities)
    {

        final Optional<Stream<AbstractEntity<?>>> assignedEntitiesOp = customPropertiesAsignmentHandler
                .map(handlerType -> centre.createAssignmentHandlerInstance(handlerType))
                .map(handler -> entities.map(entity -> {handler.assignValues(entity); return entity;}));

        final Stream<AbstractEntity<?>> assignedEntities = assignedEntitiesOp.orElse(entities);

        final Optional<Stream<AbstractEntity<?>>> completedEntitiesOp = propertiesDefinitions.map(customProps -> assignedEntities.map(entity -> {
            for (final ResultSetProp<AbstractEntity<?>> customProp : customProps) {
                if (customProp.propDef.isPresent()) {
                    final PropDef<?> propDef = customProp.propDef.get();
                    final String propertyName = CalculatedProperty.generateNameFrom(propDef.title);
                    if (propDef.value.isPresent()) {
                        entity.set(propertyName, propDef.value.get());
                    }
                }
            }
            return entity;
        }));

        return completedEntitiesOp.orElse(assignedEntities);
    }

}
