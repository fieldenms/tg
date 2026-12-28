package ua.com.fielden.platform.web_api;

import graphql.schema.DataFetchingEnvironment;
import graphql.schema.SelectedField;
import jakarta.annotation.Nullable;
import ua.com.fielden.platform.dao.QueryExecutionModel;
import ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.query.fluent.EntityQueryProgressiveInterfaces.StandaloneOrderBy.IOrderingItem;
import ua.com.fielden.platform.entity.query.fluent.EntityQueryProgressiveInterfaces.StandaloneOrderBy.IOrderingItemCloseable;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.entity.query.model.OrderingModel;
import ua.com.fielden.platform.entity_centre.review.DynamicPropertyAnalyser;
import ua.com.fielden.platform.types.tuples.T2;
import ua.com.fielden.platform.web_api.exceptions.WebApiException;

import java.util.*;
import java.util.stream.Stream;

import static com.google.common.collect.Streams.stream;
import static graphql.schema.GraphQLTypeUtil.isList;
import static graphql.schema.GraphQLTypeUtil.unwrapNonNull;
import static java.lang.Byte.parseByte;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNullElse;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.stream.Collectors.*;
import static ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering.ASCENDING;
import static ua.com.fielden.platform.domaintree.centre.IOrderingRepresentation.Ordering.DESCENDING;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.from;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.orderBy;
import static ua.com.fielden.platform.entity_centre.review.DynamicQueryBuilder.createConditionProperty;
import static ua.com.fielden.platform.entity_centre.review.DynamicQueryBuilder.createJoinCondition;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.EntityUtils.fetchNotInstrumentedWithKeyAndDesc;
import static ua.com.fielden.platform.utils.StreamUtils.foldLeft;
import static ua.com.fielden.platform.web_api.FieldSchema.ORDER;

/// Utilities for querying root fields in GraphQL.
///
public class RootEntityUtils {

    public static final String WARN_ORDER_PRIORITIES_ARE_NOT_DISTINCT = "Order priorities are not distinct.";
    public static final String ERR_DUPLICATE_FIELD = "Selected non-root fields must be unique. Duplicate field [%s] under aliases: %s.";
    public static final String ERR_ORDER_UNDER_COLLECTIONAL = "Field [%s] cannot be ordered, as it is under collectional property [%s].";

    /// Creates an EQL model for retrieving the root field of `environment` and its selection set, together with an optional warning about ordering.
    ///
    public static <T extends AbstractEntity<?>> T2<Optional<String>, QueryExecutionModel<T, EntityResultQueryModel<T>>> generateQueryModelFrom(
            final DataFetchingEnvironment environment,
            final Class<T> entityType,
            final GraphQLCommon common)
    {
        final var selectedFields = common.allSelectedFields(environment);
        Stream.concat(validateDuplicateFields(selectedFields, common),
                      validateOrderUnderCollectionalFields(selectedFields, common))
                .findFirst()
                .ifPresent(error -> {
                    throw new WebApiException(error);
                });
        final var selectedOrders = Stream.concat(
                        Stream.of(createSelectedOrder("", environment.getArguments())),
                        selectedFields.stream().map(field -> createSelectedOrder(field, common)))
                .flatMap(Optional::stream)
                .toList();
        final Optional<String> optionalWarning = selectedOrders.stream().mapToInt(SelectedOrder::priority).distinct().count() < selectedOrders.size()
                ? of(WARN_ORDER_PRIORITIES_ARE_NOT_DISTINCT)
                : empty();
        final var orders = selectedOrders.isEmpty() ? List.of(new SelectedOrder("", ASCENDING, 1)) : selectedOrders;
        final var qem = from(createJoinCondition(entityType).where()
                                     .condition(EntityCondToEqlCompiler.compile(entityType, environment, common, EntityCondValidator.DEFAULT_PARAMETERS))
                                     .model()
                                     .setFilterable(true)) // filterable to support IFilter part of the model
                // KEY_AND_DESC strategy for root entities is required for loading collectional associations
                // linked through key of root entity; explicit fetching of all keys in GraphQL query does not always work.
                .with(fetchNotInstrumentedWithKeyAndDesc(entityType)
                      .with(selectedFields.stream()
                                    .filter(FieldSchema::isPropertyField)
                                    .map(common::toPropertyPath)
                                    .collect(toSet()))
                      .fetchModel())
                .with(mkOrderingModel(orders, entityType))
                .lightweight() // avoid fetching instrumented entities
                .model();
        return t2(optionalWarning, qem);
    }

    /// Returns an error for each field that `fields` contain more than once, under different aliases.
    ///
    public static Stream<String> validateDuplicateFields(final Iterable<SelectedField> fields, final GraphQLCommon common) {
        return stream(fields)
                .collect(groupingBy(SelectedField::getQualifiedName, LinkedHashMap::new, toList()))
                .entrySet()
                .stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> ERR_DUPLICATE_FIELD.formatted(
                        common.propertyPathFromSelectedFieldName(entry.getKey()),
                        entry.getValue().stream().map(field -> requireNonNullElse(field.getAlias(), "<none>")).collect(joining(", "))));
    }

    /// Returns an error for each field among `fields` that has argument `order` with a value other than `null`,
    /// and is selected under a field for a collectional property, at any depth.
    ///
    /// Assumption: if a GraphQL field has a List type, it represents a collectional property.
    ///
    public static Stream<String> validateOrderUnderCollectionalFields(final Iterable<SelectedField> fields, final GraphQLCommon common) {
        return stream(fields)
                .filter(field -> field.getArguments().get(ORDER) != null)
                .flatMap(field -> Stream.iterate(field.getParentField(), Objects::nonNull, SelectedField::getParentField)
                        .filter(ancestor -> FieldSchema.isPropertyField(ancestor) && isList(unwrapNonNull(ancestor.getType())))
                        .findFirst()
                        .map(collectional -> ERR_ORDER_UNDER_COLLECTIONAL.formatted(common.toPropertyPath(field), common.toPropertyPath(collectional)))
                        .stream());
    }

    private static @Nullable OrderingModel mkOrderingModel(
            final List<SelectedOrder> orders,
            final Class<? extends AbstractEntity<?>> entityType)
    {
        if (orders.isEmpty()) {
            return null;
        }

        final var sortedOrders = orders.stream().sorted(comparing(SelectedOrder::priority)).toList();
        return foldLeft(sortedOrders.subList(1, sortedOrders.size()),
                        appendPropOrder(orderBy(), sortedOrders.getFirst(), entityType),
                        (acc, order) -> appendPropOrder(acc, order, entityType))
                .model();
    }

    private static IOrderingItemCloseable appendPropOrder(
            final IOrderingItem model,
            final SelectedOrder order,
            final Class<? extends AbstractEntity<?>> entityType)
    {
        // We use `prop` rather than `yield` -- ordering by yield is only required for ad-hoc calculated properties that are not supported in Web API yet.
        // `createConditionProperty` is required because of the need to have property prepended with alias.
        final var part = model.prop(createConditionProperty(new DynamicPropertyAnalyser(entityType, order.property()).getCriteriaFullName()));
        return ASCENDING.equals(order.ordering()) ? part.asc() : part.desc();
    }

    /// Creates [SelectedOrder] for a selected field named `property` with specified arguments `arguments`.
    /// Returns an empty optional if the arguments specify no order.
    ///
    private static Optional<SelectedOrder> createSelectedOrder(
            final CharSequence property,
            final Map<String, Object> arguments)
    {
        final var orderVal = arguments.get(ORDER);
        if (orderVal == null) {
            return empty();
        }
        // "ASC_1", "DESC_1", "ASC_2", "DESC_2" and so on
        final var order = (String) orderVal;
        final byte priority = parseByte(order.substring(order.length() - 1));
        return of(new SelectedOrder(property.toString(),
                                    "ASC".equals(order.substring(0, order.length() - 2)) ? ASCENDING : DESCENDING,
                                    priority));
    }

    /// Creates [SelectedOrder] for a selected field.
    ///
    private static Optional<SelectedOrder> createSelectedOrder(final SelectedField field, final GraphQLCommon common) {
        return createSelectedOrder(common.toPropertyPath(field), field.getArguments());
    }

    private record SelectedOrder (String property, Ordering ordering, int priority) {}

}
