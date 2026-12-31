package ua.com.fielden.platform.web.factories.webui;

import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static org.restlet.data.Status.CLIENT_ERROR_NOT_FOUND;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.SAVE_AS_NAME;

import java.util.Optional;

import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Status;
import org.restlet.routing.Template;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.reflection.ClassesRetriever;
import ua.com.fielden.platform.types.tuples.T2;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.custom_view.AbstractCustomView;
import ua.com.fielden.platform.web.view.master.EntityMaster;

/**
 * Contains a set of utilities for Web UI resource factories.
 *
 * @author TG Team
 *
 */
public class ResourceFactoryUtils {

    /// Rejects `request` with [Status#CLIENT_ERROR_NOT_FOUND] if its path is longer than the one that the resource is attached to, except for a trailing slash.
    ///
    /// The login and password reset resources are attached to the default host of an application, which compares only the beginning of a path ([Template#MODE_STARTS_WITH]).
    /// Without this check, `/loginx` and `/login/x` would lead to the resource that is attached to `/login`, and so would bypass rules for `/login` in a reverse proxy, e.g., a limit on the rate of requests.
    ///
    /// A trailing slash is accepted, as the service worker redirects to `/login/`, and applications send emails with links that start with it.
    ///
    /// @return  `true` if the request was rejected
    ///
    static boolean rejectIfPathIsLonger(final Request request, final Response response) {
        final String remainingPath = request.getResourceRef().getRemainingPart(false /* decode */, false /* query */);
        if (isEmpty(remainingPath) || "/".equals(remainingPath)) {
            return false;
        }
        response.setStatus(CLIENT_ERROR_NOT_FOUND);
        return true;
    }

    /**
     * Finds the entity master in {@code webUiConfig} by the value of {@code request} attribute {code entityType}.
     * Also, refer {@link #getEntityMaster(Class, IWebUiConfig)}.
     *
     * @param request
     * @param webUiConfig
     * @return – entity master or null
     */
    static EntityMaster<? extends AbstractEntity<?>> getEntityMaster(final Request request, final IWebUiConfig webUiConfig) {
        final String entityType = (String) request.getAttributes().get("entityType");
        return getEntityMaster(entityType, webUiConfig);
    }

    /**
     * Finds the entity master in {@code webUiConfig} by {@code entityTypeString}.
     * Also, refer {@link #getEntityMaster(Class, IWebUiConfig)}.
     *
     * @param entityTypeString
     * @param webUiConfig
     * @return – entity master or null
     */
    public static EntityMaster<? extends AbstractEntity<?>> getEntityMaster(final String entityTypeString, final IWebUiConfig webUiConfig) {
        final Class<? extends AbstractEntity<?>> entityType = (Class<? extends AbstractEntity<?>>) ClassesRetriever.findClass(entityTypeString);
        return getEntityMaster(entityType, webUiConfig);
    }

    /**
     * Finds the entity master in {@code webUiConfig} by {@code entityType}.
     * If {@code entityType} has no master then its superclass is checked.
     * This is mainly useful in a context of entity centres for synthetic entities that are based on persistent entities, but have not master on their own.
     *
     * @param entityTypeString
     * @param webUiConfig
     * @return – entity master or null
     */
    public static EntityMaster<? extends AbstractEntity<?>> getEntityMaster(final Class<? extends AbstractEntity<?>> entityType, final IWebUiConfig webUiConfig) {
        final EntityMaster<? extends AbstractEntity<?>> entityMaster = webUiConfig.getMasters().get(entityType);
        if (entityMaster == null) {
            final Class<? extends AbstractEntity<?>> superEntityType = (Class<? extends AbstractEntity<?>>) entityType.getSuperclass();
            return webUiConfig.getMasters().get(superEntityType);
        }
        return entityMaster;
    }

    /**
     * Finds the entity centre using 'miType' request attribute inside 'webUiConfig'.
     *
     * @param request
     * @param webUiConfig
     * @return
     */
    static EntityCentre<AbstractEntity<?>> getEntityCentre(final Request request, final IWebUiConfig webUiConfig) {
        return getEntityCentre((String) request.getAttributes().get("mitype"), webUiConfig);
    }
    
    /**
     * Extracts {@code saveAsName} from entity centre or selection criteria HTTP request attributes.
     *
     * @param request
     * @return
     */
    public static Optional<String> extractSaveAsName(final Request request) {
        final String saveAsName = ((String) request.getAttributes().get(SAVE_AS_NAME)).replaceFirst("default", "").replace("%20", " ");
        return "".equals(saveAsName) ? empty() : of(saveAsName);
    }
    
    /**
     * Extracts pair {@code (wasLoadedPreviously, configUuid)} from criteria retrieval request attribute.
     *
     * @param request
     * @return
     */
    public static T2<Boolean, Optional<String>> wasLoadedPreviouslyAndConfigUuid(final Request request) {
        final String str = (String) request.getAttributes().get(SAVE_AS_NAME);
        final String configUuidStr = str.substring(1); // remove 'wasLoadedPreviously' character at the beginning
        return t2(
            str.charAt(0) == '+' ? TRUE : FALSE,
            isEmpty(configUuidStr) ? empty() : of(configUuidStr)
        );
    }
    
    /**
     * Finds the entity centre using 'mitypeString' inside 'webUiConfig'.
     *
     * @param mitypeString
     * @param webUiConfig
     * @return
     */
    public static EntityCentre<AbstractEntity<?>> getEntityCentre(final String mitypeString, final IWebUiConfig webUiConfig) {
        final Class<MiWithConfigurationSupport<AbstractEntity<?>>> miType = (Class<MiWithConfigurationSupport<AbstractEntity<?>>>) ClassesRetriever.findClass(mitypeString);
        return (EntityCentre<AbstractEntity<?>>) webUiConfig.getCentres().get(miType);
    }

    public static AbstractCustomView getCustomView(final String viewName, final IWebUiConfig webUiConfig) {
        return webUiConfig.getCustomViews().get(viewName);
    }
}
