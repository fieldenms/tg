package ua.com.fielden.platform.web_api;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import graphql.ExecutionInput;
import graphql.ExecutionResult;
import graphql.GraphQLError;
import graphql.analysis.MaxQueryDepthInstrumentation;
import graphql.schema.*;
import graphql.schema.GraphQLObjectType.Builder;
import graphql.validation.QueryComplexityLimits;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.eql.meta.QuerySourceInfoProvider;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.utils.ImmutableListUtils;
import ua.com.fielden.platform.utils.Pair;
import ua.com.fielden.platform.web.interfaces.IEntityMasterUrlProvider;

import java.lang.reflect.Field;
import java.util.*;
import java.util.stream.Stream;

import static graphql.GraphQL.newGraphQL;
import static graphql.Scalars.GraphQLString;
import static graphql.schema.FieldCoordinates.coordinates;
import static graphql.schema.GraphQLCodeRegistry.newCodeRegistry;
import static graphql.schema.GraphQLFieldDefinition.newFieldDefinition;
import static graphql.schema.GraphQLObjectType.newObject;
import static graphql.schema.GraphQLSchema.newSchema;
import static java.lang.String.format;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.stream.Collectors.toCollection;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTree.reflectionProperty;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation.constructKeysAndProperties;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation.isExcluded;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.AbstractUnionEntity.unionProperties;
import static ua.com.fielden.platform.reflection.Finder.findFieldByName;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.isCollectional;
import static ua.com.fielden.platform.reflection.TitlesDescsGetter.getEntityTitleAndDesc;
import static ua.com.fielden.platform.streaming.ValueCollectors.toLinkedHashMap;
import static ua.com.fielden.platform.utils.EntityUtils.*;
import static ua.com.fielden.platform.utils.Pair.pair;
import static ua.com.fielden.platform.web_api.FieldSchema.*;
import static ua.com.fielden.platform.web_api.GraphQLCommon.QUERY_TYPE_NAME;
import static ua.com.fielden.platform.web_api.GraphQLCommon.URL_FIELD_NAME;
import static ua.com.fielden.platform.web_api.GraphQLPropertyDataFetcher.fetching;
import static ua.com.fielden.platform.web_api.WebApiUtils.*;

/// GraphQL-based implementation of the TG Web API using [graphql-java](https://github.com/graphql-java/graphql-java).
///
/// At this stage only the `query` operation type is supported.
///
@Singleton
public class GraphQLService implements IWebApi {

    private static final Logger LOGGER = getLogger(GraphQLService.class);

    public static final int DEFAULT_MAX_QUERY_DEPTH = 15; // this is the lowest value needed to load schema in GraphiQL editor (for version >= 3.2.3)
    public static final int DEFAULT_MAX_PAGE_CAPACITY = 100;

    private static final GraphQLFieldDefinition URL_FIELD = newFieldDefinition()
            .name(URL_FIELD_NAME)
            .description("URL of the entity master for this entity, or `null` if there is none.")
            .type(GraphQLString)
            .build();

    private static final String
            ERR_EXECUTING_QUERY = "Query [%s] execution completed with errors [%s].",
            ERR_EXECUTING_QUERY_WITH_EX = "Query [%s] execution completed with exception.";
    public static final String
            WARN_INSUFFICIENT_MAX_QUERY_DEPTH = "Web API maximum query depth [%s] is insufficient for GraphiQL editor. Minimum value [" + DEFAULT_MAX_QUERY_DEPTH + "] was used.";

    private final GraphQLSchema schema;
    private final GraphQLCommon common;

    /// Creates a GraphQLService instance based on `applicationDomainProvider` which contains all entity types.
    ///
    /// @param authorisationModel  an auth model to authorise running of Web API queries and their [FieldVisibility]
    ///
    @Inject
    protected GraphQLService(
        final IApplicationDomainProvider applicationDomainProvider,
        final QuerySourceInfoProvider querySourceInfoProvider,
        final ICompanionObjectFinder coFinder,
        final IAuthorisationModel authorisationModel,
        final ISecurityTokenProvider securityTokenProvider,
        final EntityTypeIntrospection entityTypeIntrospection,
        final EntityAggregation entityAggregation,
        final FluentConditions fluentConditions,
        final GraphQLCommon common,
        final IEntityMasterUrlProvider entityMasterUrlProvider)
    {
        try {
            LOGGER.info("GraphQL Web API...");
            this.common = common;

            final GraphQLCodeRegistry.Builder codeRegistryBuilder = newCodeRegistry();

            LOGGER.info("\tBuilding dictionary...");
            final var queryableTypes = common.streamQueryableTypes(applicationDomainProvider).collect(toCollection(LinkedHashSet::new));
            // The dictionary must list all referenced types.
            final var dictionary = createDictionary(common.streamVisibleTypes(applicationDomainProvider).collect(toCollection(LinkedHashSet::new)), querySourceInfoProvider);
            final var urlFetcher = urlFetcher(entityMasterUrlProvider);
            dictionary.forEach((entityType, graphQlType) -> {
                if (common.isUrlFieldApplicable(entityType)) {
                    codeRegistryBuilder.dataFetcher(coordinates(graphQlType.getName(), URL_FIELD_NAME), urlFetcher);
                }
            });

            LOGGER.info("\tBuilding query type...");
            final GraphQLObjectType queryType = createQueryType(queryableTypes, coFinder, codeRegistryBuilder, authorisationModel, securityTokenProvider);

            LOGGER.info("\tBuilding field visibility...");
            codeRegistryBuilder.fieldVisibility(new FieldVisibility(authorisationModel, queryableTypes, securityTokenProvider));

            LOGGER.info("\tBuilding default data fetcher...");
            codeRegistryBuilder.defaultDataFetcher(env -> fetching(env.getFieldDefinition().getName()));

            LOGGER.info("\tBuilding schema...");
            schema = fluentConditions.enhanceSchema(entityAggregation.enhanceSchema(entityTypeIntrospection.enhanceSchema(
                    newSchema()
                    .codeRegistry(codeRegistryBuilder.build())
                    .query(queryType)
                    .additionalTypes(new LinkedHashSet<>(dictionary.values()))
                    .additionalDirective(PROPERTY_DIRECTIVE)
                    .build())));

            LOGGER.info("GraphQL Web API...done");
        } catch (final Throwable t) {
            LOGGER.error("GraphQL Web API error.", t);
            throw t;
        }
    }

    @Override
    public Map<String, Object> execute(final Map<String, Object> input) {
        try {
            final var graphQL = newGraphQL(schema)
                    .queryExecutionStrategy(new GraphQLAsyncExecutionStrategy(new GraphQLSimpleDataFetcherExceptionHandler()))
                    .instrumentation(new MaxQueryDepthInstrumentation(common.maxQueryDepth()))
                    .build();
            // Some errors in the query, e.g., OneOfTooManyKeysException, are thrown rather than captured in the result.
            Map<String, Object> result;
            try {
                result = graphQL.execute(
                                ExecutionInput.newExecutionInput()
                                        .query(WebApiUtils.query(input))
                                        .operationName(WebApiUtils.operationName(input).orElse(null))
                                        .variables(WebApiUtils.variables(input))
                                        // Align graphql-java's default query-complexity limits (introduced in 26.0) with the configured maximum query depth,
                                        // so that raising `web.api.maxQueryDepth` above graphql-java's default of 100 is not silently capped at 100.
                                        // The field-count guard is retained at its default, as a safeguard against pathologically large queries.
                                        .graphQLContext(ctx -> ctx.put(
                                                QueryComplexityLimits.KEY,
                                                QueryComplexityLimits.newLimits()
                                                        .maxDepth(common.maxQueryDepth())
                                                        .maxFieldsCount(QueryComplexityLimits.DEFAULT_MAX_FIELDS_COUNT)
                                                        .build())))
                        .toSpecification();
            } catch (final RuntimeException e) {
                if (e instanceof GraphQLError error) {
                    result = ExecutionResult.newExecutionResult().addError(error).build().toSpecification();
                }
                // Any other exception is unexpected.
                else {
                    throw e;
                }
            }
            final var errors = errors(result);
            if (!errors.isEmpty()) {
                LOGGER.error(() -> ERR_EXECUTING_QUERY.formatted(input, errors));
            }
            return result;
        } catch (final Throwable throwable) {
            LOGGER.error(() -> ERR_EXECUTING_QUERY_WITH_EX.formatted(input), throwable);
            throw throwable;
        }
    }

    /// Creates a GraphQL dictionary (aka GraphQL "additional types") for the specified entity types.
    ///
    /// The set of resultant types can be smaller than the specified one.
    /// See [#createGraphQLTypeFor(Class, QuerySourceInfoProvider)] for more details.
    ///
    private Map<Class<? extends AbstractEntity<?>>, GraphQLNamedType> createDictionary(
            final Set<Class<? extends AbstractEntity<?>>> entityTypes,
            final QuerySourceInfoProvider querySourceInfoProvider)
    {
        return entityTypes.stream()
            .map(entityType -> createGraphQLTypeFor(entityType, querySourceInfoProvider))
            .flatMap(optType -> optType.map(Stream::of).orElseGet(Stream::empty))
            .sorted((pair1, pair2) -> pair1.getKey().getSimpleName().compareTo(pair2.getKey().getSimpleName()))
            .collect(toLinkedHashMap(Pair::getKey, Pair::getValue));
    }

    /// Creates the "query" type that will contain root fields.
    ///
    /// Root fields are named using [GraphQLCommon#rootFieldName].
    ///
    /// @param entityTypes          entity types to register as root fields
    /// @param codeRegistryBuilder  a place to register root data fetchers
    ///
    private GraphQLObjectType createQueryType(
            final Set<Class<? extends AbstractEntity<?>>> entityTypes,
            final ICompanionObjectFinder coFinder,
            final GraphQLCodeRegistry.Builder codeRegistryBuilder,
            final IAuthorisationModel authorisationModel,
            final ISecurityTokenProvider securityTokenProvider)
    {
        final Builder queryTypeBuilder = newObject().name(QUERY_TYPE_NAME).description("Query following **entities** represented as GraphQL root fields:");
        entityTypes.forEach(entityType -> {
            final String simpleTypeName = entityType.getSimpleName();
            final String fieldName = common.rootFieldName(entityType);
            queryTypeBuilder.field(newFieldDefinition()
                .name(fieldName)
                .description(format("Query %s.", bold(getEntityTitleAndDesc(entityType).getKey())))
                .argument(ORDER_ARGUMENT)
                .argument(PAGE_NUMBER_ARGUMENT)
                .argument(PAGE_CAPACITY_ARGUMENT)
                .type(new GraphQLList(new GraphQLTypeReference(simpleTypeName))));
            codeRegistryBuilder.dataFetcher(coordinates(QUERY_TYPE_NAME, fieldName), new RootEntityFetcher<>(entityType, coFinder, authorisationModel, securityTokenProvider, common));
        });
        return queryTypeBuilder.build();
    }

    /// Creates a GraphQL object type for querying `entityType`.
    /// The result is an empty optional if `entityType` has no suitable fields for querying.
    ///
    private Optional<Pair<Class<? extends AbstractEntity<?>>, GraphQLObjectType>> createGraphQLTypeFor(
            final Class<? extends AbstractEntity<?>> entityType,
            final QuerySourceInfoProvider querySourceInfoProvider)
    {
         // Generic type exclusion logic for root types (exclude abstract entity types, types without KeyType annotation, etc.).
        if (isExcluded(entityType, "")) {
            return empty();
        }
        final var graphQLFieldDefinitions = propertiesForGraphQlFields(entityType, querySourceInfoProvider).stream()
            .filter(field -> !isExcluded(entityType, reflectionProperty(field.getName())))
            .map(field -> createGraphQLFieldDefinition(entityType, field.getName()))
            .flatMap(optField -> optField.map(Stream::of).orElseGet(Stream::empty))
            .collect(toCollection(ArrayList::new));
        if (!graphQLFieldDefinitions.isEmpty()) {
            if (common.isUrlFieldApplicable(entityType)) {
                graphQLFieldDefinitions.add(URL_FIELD);
            }
            return of(pair(entityType, newObject()
                .name(entityType.getSimpleName())
                .description(titleAndDescRepresentation(getEntityTitleAndDesc(entityType)))
                .fields(graphQLFieldDefinitions).build()
            ));
        }
        return empty();
    }

    /// Returns the fields of `entityType` that are candidates for becoming GraphQL fields.
    ///
    /// For a union type, these are its members.
    /// For any other type, these are its retrievable properties, together with collectional properties, and `id`, which [FieldVisibility] relies on.
    /// Crit-only properties are left out, as a query never retrieves them.
    ///
    /// For a composite key, property `key` itself is also included.
    ///
    @SuppressWarnings("unchecked")
    private static List<Field> propertiesForGraphQlFields(
            final Class<? extends AbstractEntity<?>> entityType,
            final QuerySourceInfoProvider querySourceInfoProvider)
    {
        if (isUnionEntityType(entityType)) {
            return unionProperties((Class<? extends AbstractUnionEntity>) entityType);
        }
        else {
            final var querySourceInfo = querySourceInfoProvider.getModelledQuerySourceInfo(entityType);
            final var properties = constructKeysAndProperties(entityType, true).stream()
                    .filter(field -> ID.equals(field.getName())
                                     || isCollectional(entityType, field.getName())
                                     || querySourceInfo.hasProp(field.getName()))
                    .filter(field -> !isCritOnly(entityType, field.getName()))
                    .toList();
            return isCompositeEntity(entityType)
                    ? ImmutableListUtils.prepend(findFieldByName(entityType, KEY), properties)
                    : properties;
        }
    }

    /// Creates a data fetcher for field `_url`, which yields the URL of the entity master for an entity, or `null` if there is none.
    /// An entity without `id`, such as an instance of a synthetic entity type that does not yield it, cannot be opened in an entity master.
    ///
    private static DataFetcher<String> urlFetcher(final IEntityMasterUrlProvider entityMasterUrlProvider) {
        return environment -> environment.getSource() instanceof AbstractEntity<?> entity && entity.getId() != null
                ? entityMasterUrlProvider.masterUrlFor(entity).orElse(null)
                : null;
    }

}
