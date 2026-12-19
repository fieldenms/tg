package ua.com.fielden.platform.web.centre;

import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.ui.config.EntityCentreConfig;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.web.app.IWebUiConfig;

import java.util.Map;
import java.util.Optional;

import static java.util.Optional.empty;
import static java.util.Optional.ofNullable;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.utils.EntityUtils.areEqual;
import static ua.com.fielden.platform.web.centre.CentreDiffSerialiser.CENTRE_DIFF_SERIALISER;
import static ua.com.fielden.platform.web.centre.CentreUpdater.*;
import static ua.com.fielden.platform.web.centre.CentreUpdaterUtils.*;
import static ua.com.fielden.platform.web.centre.CentreUtils.isFreshCentreChanged;
import static ua.com.fielden.platform.web.utils.EntityResourceUtils.getEntityType;

/// Reads the configuration that an entity centre opens with by default, and leaves all saved state as it is.
///
/// Opening a centre and [CentreUpdater#updateCentre] save missing surrogate centres, update inherited configurations from upstream, and change which configuration is preferred.
/// This class determines what opening the centre would result in, and is therefore suitable for requests that are made without the user opening the centre.
///
public final class PreferredCentreReader {

    private static final Logger LOGGER = getLogger();

    private PreferredCentreReader() {}

    /// A configuration of an entity centre.
    ///
    /// @param saveAsName  the title of the configuration, which is empty for the default one
    /// @param centre      the criteria and the other settings of the configuration
    ///
    public record PreferredCentre(Optional<String> saveAsName, ICentreDomainTreeManagerAndEnhancer centre) {}

    /// Reads the configuration of `user` that a standalone centre opens with by default, on the device profile of the request being served.
    ///
    /// - It is the preferred configuration, which is the one loaded last, or the default configuration if there is none.
    /// - It includes the changes that the user has not saved.
    /// - An inherited configuration without such changes is read from upstream, as opening the centre would update it.
    /// - The default configuration of a centre that clears its criteria upon running automatically has the default criteria.
    ///
    public static PreferredCentre readPreferredCentre(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder,
        final ICentreConfigSharingModel sharingModel
    ) {
        final var saveAsName = retrievePreferredConfigName(user, miType, companionFinder, webUiConfig);
        final Optional<ICentreDomainTreeManagerAndEnhancer> maybeCentre;
        if (saveAsName.isPresent()) {
            maybeCentre = readConfig(user, miType, FRESH_CENTRE_NAME, saveAsName, companionFinder)
                .map(freshConfig -> {
                    final var freshCentre = restoreCentre(freshConfig, miType, webUiConfig, companionFinder);
                    return findUpstreamConfig(freshConfig, user, miType, companionFinder, sharingModel)
                        .map(upstreamConfig -> restoreCentre(upstreamConfig, miType, webUiConfig, companionFinder))
                        .filter(upstreamCentre -> !isFreshCentreChanged(
                            freshCentre,
                            readConfig(user, miType, SAVED_CENTRE_NAME, saveAsName, companionFinder).map(savedConfig -> restoreCentre(savedConfig, miType, webUiConfig, companionFinder)).orElse(upstreamCentre)
                        ))
                        .orElse(freshCentre);
                });
        } else if (areCriteriaClearedUponOpening(user, miType, webUiConfig, companionFinder)) {
            maybeCentre = empty();
        } else {
            maybeCentre = readConfig(user, miType, FRESH_CENTRE_NAME, saveAsName, companionFinder).map(freshConfig -> restoreCentre(freshConfig, miType, webUiConfig, companionFinder));
        }
        return new PreferredCentre(saveAsName, maybeCentre.orElseGet(() -> getDefaultCentre(miType, webUiConfig)));
    }

    /// Determines whether opening the default configuration runs the centre automatically, which clears its criteria.
    ///
    private static boolean areCriteriaClearedUponOpening(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        return ofNullable(webUiConfig.getCentres().get(miType)).map(EntityCentre::isRunAutomaticallyAndNotAllowCustomised).orElse(false)
               && updateCentreRunAutomatically(user, miType, empty(), companionFinder, webUiConfig, null);
    }

    /// Finds the configuration of another user, from which `freshConfig` of `user` is inherited, either from base or from shared.
    ///
    private static Optional<EntityCentreConfig> findUpstreamConfig(
        final EntityCentreConfig freshConfig,
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final ICompanionObjectFinder companionFinder,
        final ICentreConfigSharingModel sharingModel
    ) {
        return ofNullable(freshConfig.getConfigUuid())
            .flatMap(configUuid -> findConfigOptByUuid(configUuid, miType, SAVED_CENTRE_NAME, companionFinder))
            .filter(savedConfig -> !areEqual(savedConfig.getOwner(), user))
            .filter(savedConfig -> savedConfig.getOwner().isBase() && areEqual(savedConfig.getOwner(), user.getBasedOnUser())
                                   || sharingModel.isSharedWith(freshConfig.getConfigUuid(), user).isSuccessful());
    }

    private static Optional<EntityCentreConfig> readConfig(
        final User user,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final String surrogateName,
        final Optional<String> saveAsName,
        final ICompanionObjectFinder companionFinder
    ) {
        return findConfigOpt(miType, user, NAME_OF.apply(surrogateName).apply(saveAsName), companionFinder, FETCH_CONFIG.with("configBody").with("configUuid"));
    }

    private static ICentreDomainTreeManagerAndEnhancer restoreCentre(
        final EntityCentreConfig config,
        final Class<? extends MiWithConfigurationSupport<?>> miType,
        final IWebUiConfig webUiConfig,
        final ICompanionObjectFinder companionFinder
    ) {
        return applyDifferences(getDefaultCentre(miType, webUiConfig), restoreDifferences(config), getEntityType(miType), companionFinder);
    }

    /// Restores the differences of `config` from the default centre.
    /// Differences that cannot be restored are treated as empty, which is what opening the centre would replace them with.
    ///
    private static Map<String, Object> restoreDifferences(final EntityCentreConfig config) {
        try {
            return CENTRE_DIFF_SERIALISER.deserialise(config.getConfigBody());
        } catch (final Exception ex) {
            LOGGER.warn(() -> "Entity centre configuration [%s] could not be restored, the default one is used instead.".formatted(config.getId()), ex);
            return createEmptyDifferences();
        }
    }

}
