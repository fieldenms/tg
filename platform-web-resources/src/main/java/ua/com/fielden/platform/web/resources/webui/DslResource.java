package ua.com.fielden.platform.web.resources.webui;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Status;
import org.restlet.representation.Representation;
import org.restlet.resource.Post;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.dsl.*;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.entity.query.IFilter;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.exceptions.InvalidRequestBodyException;
import ua.com.fielden.platform.web.utils.EntityResourceUtils.PropertyAssignmentErrorHandler;
import ua.com.fielden.platform.web.utils.EntityRestorationUtils;
import ua.com.fielden.platform.web.view.master.EntityMaster;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.stripIfNeeded;
import static ua.com.fielden.platform.security.tokens.Template.EXECUTE;
import static ua.com.fielden.platform.security.tokens.TokenUtils.findToken;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.CollectionUtil.linkedMapOf;
import static ua.com.fielden.platform.web.resources.RestServerUtil.ERR_INVALID_REQUEST_BODY;
import static ua.com.fielden.platform.web.utils.WebUiResourceUtils.handleUndesiredExceptions;
import static ua.com.fielden.platform.web.utils.WebUiResourceUtils.restoreCentreContextHolder;

/// The web resource behind editors for text in domain-specific languages, which delegates to implementations of [IDslSupport].
/// It only reads data.
///
/// The implementation is the one configured with `asDslText` for a property in the master for a type of entities.
/// Both are identified by the URI, and are matched with the registered masters, so a request cannot refer to other types.
///
/// The body is an instance of [CentreContextHolder], from which the entity is restored with its unsaved changes, as for autocompletion.
/// A persisted entity is retrieved with the data filter, [IFilter].
/// The text being edited is separate from the entity, as custom property [#TEXT], and the position of the caret is [#CARET].
///
/// The response is a JSON object.
///
/// - [#ANALYSIS]: `{"problems": [{"start", "end", "message", "replacement"}], "tokens": [{"start", "end", "kind"}], "triggerCharacters"}`, see [DslAnalysis] and [IDslSupport#triggerCharacters()].
/// - [#COMPLETION]: `{"completions": [{"start", "end", "text", "label", "kind", "colouredAs", "type", "description", "example", "alias"}]}`, see [DslCompletion].
///
/// Optional values are omitted if they are missing.
///
/// Requests are refused with the following statuses, and none of them reaches the language support:
///
/// - `404 Not Found` -- if there is no such operation, no such master, or no editor of this kind for the property.
///   Also, if the entity does not exist or is not visible to the user.
/// - `403 Forbidden` -- if the user does not have the token for the language support, or there is no such token, see [IDslSupport].
///   This is determined before the body is read.
/// - `400 Bad Request` -- if the body is invalid, or the text is longer than supported, see [IDslSupport#maxSupportedLength].
///
/// A failure of the language support is logged with its cause, and is responded to with status `500 Internal Server Error` and a generic message.
///
public class DslResource extends AbstractWebResource {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final String ANALYSIS = "analysis", COMPLETION = "completion";
    public static final String TEXT = "@@text", CARET = "@@caret";

    public static final String
            ERR_NOT_FOUND = "There is no such language support.",
            ERR_NOT_AUTHORISED = "The language support is not authorised.",
            ERR_ENTITY_NOT_FOUND = "The entity could not be found.",
            ERR_TEXT_IS_TOO_LONG = "The text should not be longer than %s characters.",
            ERR_SUPPORT_FAILED = "The language support has failed.";

    private static final String
            WARN_NOT_FOUND = "There is no language support for [%s].",
            WARN_INVALID_TEXT = "The body of a request for language support has no string [%s].",
            WARN_INVALID_CARET = "The body of a request for completions has no position [%s] within its text.",
            WARN_INVALID_ENTITY = "The body of a request for language support should have either an identifier or a new entity of type [%s].",
            WARN_ENTITY_NOT_FOUND = "The entity for language support [%s] could not be restored.",
            ERR_NO_TOKEN = "Language support [%s] is not available to users, as security token [%s] does not exist.",
            ERR_SUPPORT_FAILED_FOR_PROPERTY = "Language support [%s] has failed for [%s.%s].",
            ERR_RANGE_EXCEEDS_TEXT = "[%s] exceeds the text, which has %s characters.";

    private final String entityTypeName;
    private final String propertyName;
    private final String operation;
    private final IWebUiConfig webUiConfig;
    private final Function<Class<? extends IDslSupport<?>>, IDslSupport<?>> supportFactory;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;
    private final ICompanionObjectFinder companionFinder;
    private final RestServerUtil restUtil;

    public DslResource(
            final String entityTypeName,
            final String propertyName,
            final String operation,
            final IWebUiConfig webUiConfig,
            final Function<Class<? extends IDslSupport<?>>, IDslSupport<?>> supportFactory,
            final IAuthorisationModel authorisationModel,
            final ISecurityTokenProvider securityTokenProvider,
            final ICompanionObjectFinder companionFinder,
            final RestServerUtil restUtil,
            final IDeviceProvider deviceProvider,
            final IDates dates,
            final Context context,
            final Request request,
            final Response response)
    {
        super(context, request, response, deviceProvider, dates);
        this.entityTypeName = entityTypeName;
        this.propertyName = propertyName;
        this.operation = operation;
        this.webUiConfig = webUiConfig;
        this.supportFactory = supportFactory;
        this.authorisationModel = authorisationModel;
        this.securityTokenProvider = securityTokenProvider;
        this.companionFinder = companionFinder;
        this.restUtil = restUtil;
    }

    @Post
    @Override
    public Representation post(final Representation envelope) {
        return handleUndesiredExceptions(getResponse(), () -> findMaster()
                .map(master -> respond(master, envelope))
                .orElseGet(() -> {
                    // The path is encoded, so it is safe to log.
                    LOGGER.warn(() -> WARN_NOT_FOUND.formatted(getReference().getPath()));
                    return refuse(Status.CLIENT_ERROR_NOT_FOUND, ERR_NOT_FOUND);
                }), restUtil);
    }

    /// Finds the master with an editor of this kind for the requested property.
    ///
    private Optional<EntityMaster<?>> findMaster() {
        return ANALYSIS.equals(operation) || COMPLETION.equals(operation)
               ? webUiConfig.getMasters().values().stream()
                       .filter(master -> master.getEntityType().getName().equals(entityTypeName) && master.dslSupportTypeFor(propertyName).isPresent())
                       .<EntityMaster<?>>map(master -> master)
                       .findFirst()
               : Optional.empty();
    }

    private <T extends AbstractEntity<?>> Representation respond(final EntityMaster<T> master, final Representation envelope) {
        if (!isAuthorised(master.dslSupportTypeFor(propertyName).orElseThrow())) {
            return refuse(Status.CLIENT_ERROR_FORBIDDEN, ERR_NOT_AUTHORISED);
        }

        final var contextHolder = restoreCentreContextHolder(envelope, restUtil);
        final Map<String, Object> customObject = contextHolder.proxiedPropertyNames().contains("customObject") ? Map.of() : contextHolder.getCustomObject();
        if (!(customObject.get(TEXT) instanceof String text)) {
            throw invalidBody(WARN_INVALID_TEXT.formatted(TEXT));
        }
        final int maxLength = IDslSupport.maxSupportedLength(master.getEntityType(), propertyName);
        if (text.length() > maxLength) {
            return refuse(Status.CLIENT_ERROR_BAD_REQUEST, ERR_TEXT_IS_TOO_LONG.formatted(maxLength));
        }

        final Function<T, Map<String, Object>> action;
        if (ANALYSIS.equals(operation)) {
            action = entity -> {
                final var support = createSupport(master);
                return toMap(support.analyse(entity, propertyName, text), support.triggerCharacters(), text);
            };
        }
        else if (customObject.get(CARET) instanceof Integer caret && caret >= 0 && caret <= text.length()) {
            action = entity -> toMap(createSupport(master).complete(entity, propertyName, text, caret), text);
        }
        else {
            throw invalidBody(WARN_INVALID_CARET.formatted(CARET));
        }

        final T entity;
        try {
            entity = restoreEntity(master, contextHolder);
        } catch (final Result failure) {
            LOGGER.warn(() -> WARN_ENTITY_NOT_FOUND.formatted(getReference().getPath()), failure);
            return refuse(Status.CLIENT_ERROR_NOT_FOUND, ERR_ENTITY_NOT_FOUND);
        }

        return callSupport(master, () -> action.apply(entity));
    }

    /// Determines whether the current user has the token for `supportType`, which is found by the simple name of the type.
    /// If there is no such token, it is an error of the application, which is logged, and nobody is authorised.
    ///
    private boolean isAuthorised(final Class<? extends IDslSupport<?>> supportType) {
        final Optional<Class<ISecurityToken>> maybeToken = findToken(supportType.getSimpleName(), EXECUTE, securityTokenProvider);
        if (maybeToken.isEmpty()) {
            LOGGER.error(() -> ERR_NO_TOKEN.formatted(supportType.getName(), EXECUTE.forClassName().formatted(supportType.getSimpleName())));
            return false;
        }
        return authorisationModel.authorise(maybeToken.get()).isSuccessful();
    }

    private <T extends AbstractEntity<?>> T restoreEntity(final EntityMaster<T> master, final CentreContextHolder contextHolder) {
        final var entityType = master.getEntityType();
        final Map<String, Object> modifHolder = contextHolder.proxiedPropertyNames().contains("modifHolder") ? Map.of() : contextHolder.getModifHolder();
        final var producedEntity = contextHolder.proxiedPropertyNames().contains("originallyProducedEntity") ? null : contextHolder.getOriginallyProducedEntity();
        // As for other requests of a master, an entity is either persisted or new.
        // Otherwise, a new one would have to be produced without its context.
        final var valid = producedEntity == null
                          ? modifHolder.get(ID) instanceof Number
                          : modifHolder.get(ID) == null && entityType.equals(stripIfNeeded(producedEntity.getClass()));
        if (!valid) {
            throw invalidBody(WARN_INVALID_ENTITY.formatted(entityType.getSimpleName()));
        }
        return EntityRestorationUtils.constructEntity(
                modifHolder,
                PropertyAssignmentErrorHandler.standard,
                entityType.cast(producedEntity),
                companionFinder.<IEntityDao<T>, T>find(entityType),
                master.createEntityProducer(),
                companionFinder).getKey();
    }

    @SuppressWarnings("unchecked")
    private <T extends AbstractEntity<?>> IDslSupport<? super T> createSupport(final EntityMaster<T> master) {
        return (IDslSupport<? super T>) supportFactory.apply(master.dslSupportTypeFor(propertyName).orElseThrow());
    }

    /// Calls the language support, whose failures should neither be disclosed to the client nor remain unnoticed.
    /// They include [StackOverflowError], which a recursive parser causes for a text that is deeply nested.
    ///
    private Representation callSupport(final EntityMaster<?> master, final Supplier<Map<String, Object>> call) {
        final Map<String, Object> result;
        try {
            result = call.get();
        } catch (final RuntimeException | StackOverflowError failure) {
            LOGGER.error(() -> ERR_SUPPORT_FAILED_FOR_PROPERTY.formatted(
                    master.dslSupportTypeFor(propertyName).map(Class::getName).orElse(""), master.getEntityType().getSimpleName(), propertyName), failure);
            return refuse(Status.SERVER_ERROR_INTERNAL, ERR_SUPPORT_FAILED);
        }
        return restUtil.webApiResultRepresentation(result);
    }

    private static Map<String, Object> toMap(final DslAnalysis analysis, final String triggerCharacters, final String text) {
        return linkedMapOf(
                t2("problems", analysis.problems().stream().map(problem -> {
                    final var map = toMap(problem.range(), text);
                    map.put("message", problem.message());
                    problem.replacement().ifPresent(replacement -> map.put("replacement", replacement));
                    return map;
                }).toList()),
                t2("tokens", analysis.tokens().stream().map(token -> {
                    final var map = toMap(token.range(), text);
                    map.put("kind", token.kind().name());
                    return map;
                }).toList()),
                t2("triggerCharacters", triggerCharacters));
    }

    private static Map<String, Object> toMap(final List<DslCompletion> completions, final String text) {
        return linkedMapOf(t2("completions", completions.stream().map(completion -> {
            final var map = toMap(completion.range(), text);
            map.put("text", completion.text());
            map.put("label", completion.label());
            map.put("kind", completion.kind().title());
            map.put("colouredAs", completion.kind().colouredAs().name());
            completion.type().ifPresent(type -> map.put("type", type));
            completion.description().ifPresent(description -> map.put("description", description));
            completion.example().ifPresent(example -> map.put("example", example));
            completion.alias().ifPresent(alias -> map.put("alias", alias));
            return map;
        }).toList()));
    }

    private static Map<String, Object> toMap(final DslRange range, final String text) {
        if (range.end() > text.length()) {
            throw new IndexOutOfBoundsException(ERR_RANGE_EXCEEDS_TEXT.formatted(range, text.length()));
        }
        final var map = new LinkedHashMap<String, Object>();
        map.put("start", range.start());
        map.put("end", range.end());
        return map;
    }

    private Representation refuse(final Status status, final String message) {
        getResponse().setStatus(status);
        return restUtil.errorJsonRepresentation(message);
    }

    /// Logs `reason`, and returns an exception for the invalid body of a request, whose message for the client is generic.
    ///
    private static InvalidRequestBodyException invalidBody(final String reason) {
        LOGGER.warn(reason);
        return new InvalidRequestBodyException(ERR_INVALID_REQUEST_BODY);
    }

}
