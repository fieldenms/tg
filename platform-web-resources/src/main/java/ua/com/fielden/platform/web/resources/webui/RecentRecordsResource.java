package ua.com.fielden.platform.web.resources.webui;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Status;
import org.restlet.representation.Representation;
import org.restlet.resource.Post;
import ua.com.fielden.platform.companion.IEntityReader;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractEntityManipulationAction;
import ua.com.fielden.platform.entity.AbstractProducerForOpenEntityMasterAction;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.entity.query.IFilter;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.eql.retrieval.QueryTimeBudget;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.Authorise;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.TokenUtils;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.exceptions.InvalidRequestBodyException;
import ua.com.fielden.platform.web.utils.WebUiResourceUtils;
import ua.com.fielden.platform.web.view.master.EntityMaster;
import ua.com.fielden.platform.web.view.master.MasterInfoProvider;

import java.time.Duration;
import java.util.*;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static java.util.stream.Collectors.*;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.*;
import static ua.com.fielden.platform.error.Result.failuref;
import static ua.com.fielden.platform.reflection.ClassesRetriever.findClass;
import static ua.com.fielden.platform.web.resources.RestServerUtil.ERR_INVALID_REQUEST_BODY;
import static ua.com.fielden.platform.web.utils.WebUiResourceUtils.handleUndesiredExceptions;

/// Provides the keys and descriptions of the records that the current user has opened last, so that they can be shown as they are now.
///
/// A client keeps only the types and identifiers of recent records, and sends them as `{"records": [{"type": "<full name of the entity type>", "id": <number>}, ...]}`.
/// The instance of a successful [Result] is a list of entities with their keys and descriptions, in the order of the request.
/// Clients convert keys to strings and determine the titles of entity types in the same way as elsewhere.
///
/// Records that are missing from the list are not available to the user, and a client should forget them:
///
/// - records that have been deleted;
/// - records of types that are not included into recent records (see [IWebUiConfig#typesIncludedIntoRecentRecords()]), or have no masters;
/// - records of types whose masters the user may not open, see [#mayOpenMasterFor(Class)];
/// - records that are not visible to the user because of [IFilter], which applies here as it does when a master retrieves an entity.
///
/// The producer of an entity can have further restrictions, which become known only once the master is being opened.
///
/// If the request fails, including when its queries exceed their time budget, the result is unsuccessful, and it tells nothing about the records.
///
/// A request may have at most [#MAX_RECORDS] records, as each identifier is a parameter of a query, and databases limit their number.
/// A request with more is refused with status `400 Bad Request`, without any queries.
///
/// A request whose body is not as described above is refused with status `400 Bad Request` too.
/// What is wrong with it is logged, without the content of the body, and the client receives a generic message.
///
public class RecentRecordsResource extends AbstractWebResource {

    private static final Logger LOGGER = LogManager.getLogger(RecentRecordsResource.class);

    public static final String KEY_RECORDS = "records", KEY_TYPE = "type", KEY_ID = "id";

    /// The number of records that a request may have.
    /// Clients keep fewer recent records, see `MAX_RECENT_RECORDS` in `tg-navigation-model.js`.
    ///
    public static final int MAX_RECORDS = 50;

    public static final String ERR_TOO_MANY_RECORDS = "A request for recent records may have at most %s records.";

    public static final String
            WARN_NO_LIST_OF_RECORDS = "The body of a request for recent records has no list [%s].",
            WARN_INVALID_RECORD = "Record [%s] of a request for recent records, counted from 0, is not an object with a string [%s] and a number [%s].";

    /// The name of the producer method that is annotated with [Authorise] to guard opening of a compound master, see [AbstractProducerForOpenEntityMasterAction].
    ///
    private static final String GUARDED_METHOD = "provideDefaultValues";

    private final Duration queryTimeBudget;
    private final IWebUiConfig webUiConfig;
    private final RestServerUtil restUtil;
    private final ICompanionObjectFinder companionFinder;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;

    /// The identity of a record, as sent by a client.
    ///
    private record RecordId(String type, Long id) {}

    public RecentRecordsResource(
            final Duration queryTimeBudget,
            final IWebUiConfig webUiConfig,
            final RestServerUtil restUtil,
            final ICompanionObjectFinder companionFinder,
            final IAuthorisationModel authorisationModel,
            final ISecurityTokenProvider securityTokenProvider,
            final IDeviceProvider deviceProvider,
            final IDates dates,
            final Context context,
            final Request request,
            final Response response)
    {
        super(context, request, response, deviceProvider, dates);
        this.queryTimeBudget = queryTimeBudget;
        this.webUiConfig = webUiConfig;
        this.restUtil = restUtil;
        this.companionFinder = companionFinder;
        this.authorisationModel = authorisationModel;
        this.securityTokenProvider = securityTokenProvider;
    }

    @Post
    public Representation findRecords(final Representation envelope) {
        return handleUndesiredExceptions(getResponse(), () -> {
            final var recordIds = restoreRecordIds(envelope);
            if (recordIds.size() > MAX_RECORDS) {
                getResponse().setStatus(Status.CLIENT_ERROR_BAD_REQUEST);
                return restUtil.errorJSONRepresentation(failuref(ERR_TOO_MANY_RECORDS, MAX_RECORDS));
            }
            return restUtil.listJsonRepresentation(QueryTimeBudget.callWithin(queryTimeBudget, () -> findAvailable(recordIds)));
        }, restUtil);
    }

    private List<RecordId> restoreRecordIds(final Representation envelope) {
        if (restUtil.restoreJsonMap(envelope).get(KEY_RECORDS) instanceof List<?> records) {
            return IntStream.range(0, records.size()).mapToObj(index -> toRecordId(records.get(index), index)).toList();
        }
        throw invalidBody(WARN_NO_LIST_OF_RECORDS.formatted(KEY_RECORDS));
    }

    private static RecordId toRecordId(final Object record, final int index) {
        if (record instanceof Map<?, ?> map && map.get(KEY_TYPE) instanceof String type && map.get(KEY_ID) instanceof Number id) {
            return new RecordId(type, id.longValue());
        }
        throw invalidBody(WARN_INVALID_RECORD.formatted(index, KEY_TYPE, KEY_ID));
    }

    /// Logs `reason`, and returns an exception for the invalid body of a request, whose message for the client is generic.
    /// [WebUiResourceUtils#handleUndesiredExceptions] responds to the exception without logging it again.
    ///
    private static InvalidRequestBodyException invalidBody(final String reason) {
        LOGGER.warn(reason);
        return new InvalidRequestBodyException(ERR_INVALID_REQUEST_BODY);
    }

    /// Finds the records that are available to the current user, in the order of `recordIds`.
    ///
    private List<AbstractEntity<?>> findAvailable(final List<RecordId> recordIds) {
        final Map<String, Set<Long>> idsByType = recordIds.stream().collect(groupingBy(RecordId::type, mapping(RecordId::id, toSet())));
        final Map<RecordId, AbstractEntity<?>> found = new HashMap<>();
        webUiConfig.typesIncludedIntoRecentRecords().stream()
                .filter(type -> idsByType.containsKey(type.getName()))
                .filter(this::mayOpenMasterFor)
                .forEach(type -> findByIds(type, idsByType.get(type.getName()))
                        .forEach(entity -> found.put(new RecordId(type.getName(), entity.getId()), entity)));
        return recordIds.stream().distinct().<AbstractEntity<?>>map(found::get).filter(Objects::nonNull).toList();
    }

    /// Determines whether the user may open the master for entities of `type`, with the token that applies when the master is opened by a link.
    ///
    /// - A simple master is opened by [AbstractEntityManipulationAction], whose producer finds the token by the name of the type, see [TokenUtils#authoriseOpening].
    /// - A compound master is opened by its own action, whose producer is annotated with the token.
    ///   If there is no annotation, opening is available to everyone.
    ///
    private boolean mayOpenMasterFor(final Class<? extends AbstractEntity<?>> type) {
        final var masterInfo = new MasterInfoProvider(webUiConfig).getMasterInfo(type);
        if (masterInfo == null) {
            return false;
        }
        final var openerType = findClass(masterInfo.getEntityType());
        return AbstractEntityManipulationAction.class.isAssignableFrom(openerType)
               ? TokenUtils.authoriseOpening(type.getSimpleName(), authorisationModel, securityTokenProvider).isSuccessful()
               : findGuard(webUiConfig.getMasters().get(openerType)).map(guard -> authorisationModel.authorise(guard.value()).isSuccessful()).orElse(true);
    }

    private static Optional<Authorise> findGuard(final EntityMaster<?> opener) {
        return opener.maybeEntityProducerType().flatMap(producerType ->
                Stream.<Class<?>>iterate(producerType, Objects::nonNull, Class::getSuperclass)
                        .flatMap(type -> Stream.of(type.getDeclaredMethods()))
                        .filter(method -> method.getName().equals(GUARDED_METHOD) && !method.isBridge())
                        .findFirst()
                        .map(method -> method.getAnnotation(Authorise.class)));
    }

    /// Finds entities in the same way as a master does, except that only keys and descriptions are retrieved, see `EntityRestorationUtils.findByIdWithFiltering`.
    ///
    private <T extends AbstractEntity<?>> List<T> findByIds(final Class<T> type, final Set<Long> ids) {
        final EntityResultQueryModel<T> query = select(type).where().prop(ID).in().values(ids.toArray(Long[]::new)).model().setFilterable(true);
        final IEntityReader<T> companion = companionFinder.findAsReader(type, true);
        return companion.getAllEntities(from(query).with(fetchKeyAndDescOnly(type)).model());
    }

}
