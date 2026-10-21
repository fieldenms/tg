package ua.com.fielden.platform.web_api;

import graphql.schema.*;
import org.apache.commons.lang3.Strings;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;
import ua.com.fielden.platform.utils.EntityUtils;
import ua.com.fielden.platform.utils.ImmutableListUtils;
import ua.com.fielden.platform.web_api.exceptions.WebApiException;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static java.util.Comparator.comparing;
import static java.util.stream.Stream.concat;
import static org.apache.commons.lang3.StringUtils.uncapitalize;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation.constructKeysAndProperties;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.AbstractUnionEntity.unionProperties;
import static ua.com.fielden.platform.reflection.Finder.findFieldByName;
import static ua.com.fielden.platform.utils.EntityUtils.*;

public class GraphQLCommon {

    /// Name of the built-in data introspection field present on every object type in GraphQL.
    public static final String __TYPENAME = "__typename";
    /// Name of the query type in every GraphQL schema in TG.
    public static final String QUERY_TYPE_NAME = "Query";

    /// Name of the GraphQL root field for the specified entity type.
    ///
    public static String rootFieldName(final Class<?> entityType) {
        return uncapitalize(entityType.getSimpleName());
    }

    /// Name of the GraphQL root field for an aggregation entity type.
    ///
    public static String rootFieldNameForAggEntity(final Class<? extends AbstractEntity<?>> entityType) {
        return "%s_agg".formatted(rootFieldName(entityType));
    }

    /// Name of the GraphQL type for the specified entity type.
    ///
    public static String graphQlTypeNameForEntity(final Class<? extends AbstractEntity<?>> entityType) {
        return entityType.getSimpleName();
    }

    /// Name of the GraphQL type for an aggregation entity type.
    ///
    public static String graphQlTypeNameForAggEntity(final Class<? extends AbstractEntity<?>> entityType) {
        return "%s_Agg".formatted(graphQlTypeNameForEntity(entityType));
    }

    /// Name of the GraphQL type for a condition entity type.
    ///
    public static String graphQlTypeNameForCondEntity(final Class<? extends AbstractEntity<?>> entityType) {
        return "%s_Cond".formatted(graphQlTypeNameForEntity(entityType));
    }

    /// True if the specified GraphQL type name represents the type of a condition entity type.
    ///
    public static boolean isCondEntityType(final CharSequence graphQlTypeName) {
        return Strings.CS.endsWith(graphQlTypeName, "_Cond");
    }

    /// Infers the simple name of an entity type associated with the specified GraphQL type name representing a condition entity type.
    ///
    public static Optional<String> entityTypeNameFromGraphQlCondEntityType(final CharSequence graphQlTypeName) {
        final var i = Strings.CS.lastIndexOf(graphQlTypeName, "_Cond");
        return i == -1 ? Optional.empty() : Optional.of(graphQlTypeName.subSequence(0, i).toString());
    }

    /// Name of the GraphQL type for a condition entity type's `cond` field.
    ///
    public static String graphQlTypeNameForCondEntityCond(final Class<? extends AbstractEntity<?>> entityType) {
        return "%s_Cond_cond".formatted(graphQlTypeNameForEntity(entityType));
    }

    /// True if the specified GraphQL type name represents the type of a condition entity type's `cond` field.
    ///
    public static boolean isCondEntityCondType(final CharSequence graphQlTypeName) {
        return Strings.CS.endsWith(graphQlTypeName, "_Cond_cond");
    }

    /// True if the specified GraphQL type represents the type of a condition entity type's `cond` field.
    ///
    public static boolean isCondEntityCondType(final GraphQLType graphQlType) {
        return graphQlType instanceof GraphQLNamedType it && isCondEntityCondType(it.getName());
    }

    /// Infers the simple name of an entity type associated with the specified GraphQL type name representing the type
    /// of a condition entity type's `cond` field.
    ///
    public static Optional<String> entityTypeNameFromGraphQlCondEntityCondType(final CharSequence graphQlTypeName) {
        final var i = Strings.CS.lastIndexOf(graphQlTypeName, "_Cond_cond");
        return i == -1 ? Optional.empty() : Optional.of(graphQlTypeName.subSequence(0, i).toString());
    }

    /// Domain types exposed as GraphQL root fields.
    ///
    /// These are synthetic and persistent types without [ua.com.fielden.platform.entity.annotation.DenyIntrospection].
    /// Union, functional and other entity types are not included.
    ///
    public static Stream<Class<? extends AbstractEntity<?>>> streamQueryableTypes(final IApplicationDomainProvider appDomainProvider) {
        return streamQueryableTypes_(appDomainProvider, EntityUtils::isIntrospectionAllowed);
    }

    /// All domain types visible in the GraphQL schema.
    ///
    /// This is [#streamQueryableTypes] together with union types, which are reachable as property types but are not root fields.
    ///
    public static Stream<Class<? extends AbstractEntity<?>>> streamVisibleTypes(final IApplicationDomainProvider appDomainProvider) {
        return concat(streamQueryableTypes(appDomainProvider),
                      streamQueryableTypes_(appDomainProvider, EntityUtils::isUnionEntityType));
    }

    /// Whether the specified type is exposed as a GraphQL root field.
    /// Types that are visible but not queryable, such as unions, can only be reached as property types.
    ///
    public static boolean isQueryableType(final Class<? extends AbstractEntity<?>> entityType) {
        return isIntrospectionAllowed(entityType);
    }

    private static Stream<Class<? extends AbstractEntity<?>>> streamQueryableTypes_(
            final IApplicationDomainProvider applicationDomainProvider,
            final Predicate<Class<? extends AbstractEntity<?>>> pred)
    {
        return applicationDomainProvider.entityTypes()
                .stream()
                .filter(type -> !isIntrospectionDenied(type) && pred.test(type))
                .sorted(comparing(Class::getSimpleName));
    }

    public static boolean containsRootFieldForType(final GraphQLSchema schema, final Class<?> type) {
        return schema.getQueryType().getFieldDefinition(rootFieldName(type)) != null;
    }

    /// Returns the fields of `entityType` that are candidates for becoming GraphQL fields.
    ///
    /// [AbstractDomainTreeRepresentation#constructKeysAndProperties] yields `key` itself for a simple key, but key members for a composite one.
    /// A composite key is selectable as a single `String`-typed field, so `key` is added for such types only.
    /// It goes first to preserve the ordering that [AbstractDomainTreeRepresentation#constructKeysAndProperties] establishes, where a key precedes everything else.
    ///
    @SuppressWarnings("unchecked")
    public static List<java.lang.reflect.Field> propertiesForGraphQlFields(final Class<? extends AbstractEntity<?>> entityType) {
        if (isUnionEntityType(entityType)) {
            return unionProperties((Class<? extends AbstractUnionEntity>) entityType);
        }
        else {
            // A crit-only property is a parameter of a query rather than a value of an entity, so a query never retrieves it.
            final var keysAndProperties = constructKeysAndProperties(entityType, true).stream()
                    .filter(field -> !isCritOnly(entityType, field.getName()))
                    .toList();
            return isCompositeEntity(entityType)
                    ? ImmutableListUtils.prepend(findFieldByName(entityType, KEY), keysAndProperties)
                    : keysAndProperties;
        }
    }

    /// Returns all selected fields for the root field in `env`, resolving any fragments that may have been present in the query.
    ///
    /// ```
    /// {
    ///   workOrder {
    ///     key
    ///     status { key }
    ///     d1: repairStart
    ///     d2: repairStart
    ///   }
    /// }
    /// =>
    /// [key, status, status.key, repairStart(alias: "d1"), repairStart(alias: "d2")]
    /// ```
    ///
    /// ### Duplicate fields
    ///
    /// Duplicate fields are processed by the GraphQL SDK according to the GraphQL specification.
    /// Therefore, after [DataFetchingEnvironment] is constructed, the SDK must have already validated the query.
    /// For posterity, the rule is documented below.
    ///
    /// Two fields with the same response key (the alias, or the field name if there is no alias) must have the same
    /// name and the same arguments.
    /// Otherwise there would be one key in the response with two possible values, which the spec forbids.
    /// For example, `key(order: DESC_2)` and `key(order: DESC_3)` will be rejected.
    ///
    public static Collection<SelectedField> allSelectedFields(final DataFetchingEnvironment env) {
        // NOTE This simple implementation suffices as long as interface and union types are not used.
        return env.getSelectionSet().getFields();
    }

    public static String toPropertyPath(final SelectedField field) {
        return propertyPathFromSelectedFieldName(field.getQualifiedName());
    }

    public static String propertyPathFromSelectedFieldName(final CharSequence name) {
        return name.toString().replace('/', '.');
    }

    /// Returns all _terminal_ fields from a selection set.
    /// A field is terminal if none of its sub-fields were selected.
    /// Each returned field's qualified name is fully qualified with respect to `selectionSet`.
    ///
    /// For example, assuming this method is called for the selection set of `workOrder`:
    ///
    /// ```
    /// {
    ///   workOrder {
    ///     key
    ///     status { key }
    ///   }
    /// }
    /// ==>
    /// ["key", "status/key"]
    /// ```
    ///
    public static List<SelectedField> terminalFields(final DataFetchingFieldSelectionSet selectionSet) {
        return selectionSet.getFields().stream().filter(fld -> fld.getSelectionSet().getImmediateFields().isEmpty()).toList();
    }

    /// The named type that is wrapped by `type`, or `type` itself if it is a named type.
    ///
    /// A list type `[T]` and a non-null type `T!` are _wrapping types_, and `T` is the type that each of them _wraps_.
    /// A wrapped type may itself be a wrapping type: `[T!]! -> [T!] -> T! -> T`.
    /// Every other type is a _named type_: a scalar, enum, object, interface, union or input object type, or a [reference][GraphQLTypeReference] to one.
    /// The named type that underlies a wrapping type is found by unwrapping it until a named type is reached.
    ///
    /// The terms are those of the GraphQL specification, under [Wrapping Types](https://spec.graphql.org/October2021/#sec-Wrapping-Types).
    /// This is preferred to [GraphQLTypeUtil#unwrapAll], which fails on a type reference, whether given one or reaching one by unwrapping.
    ///
    public static GraphQLNamedType unwrapNamedType(final GraphQLType type) {
        return switch (type) {
            case GraphQLModifiedType wrapper -> unwrapNamedType(wrapper.getWrappedType());
            case GraphQLNamedType named -> named;
            default -> throw new InvalidArgumentException("Type [%s] is neither a wrapping type nor a named type.".formatted(type));
        };
    }

}
