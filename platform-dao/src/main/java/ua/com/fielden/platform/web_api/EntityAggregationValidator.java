package ua.com.fielden.platform.web_api;

import graphql.schema.DataFetchingEnvironment;
import graphql.schema.DataFetchingFieldSelectionSet;
import graphql.schema.GraphQLScalarType;
import graphql.schema.SelectedField;
import ua.com.fielden.platform.web_api.EntityAggregation.Fields;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static graphql.Scalars.GraphQLInt;
import static graphql.schema.GraphQLTypeUtil.isList;
import static graphql.schema.GraphQLTypeUtil.unwrapNonNull;
import static java.util.stream.Collectors.toSet;
import static ua.com.fielden.platform.utils.StreamUtils.concat;
import static ua.com.fielden.platform.web_api.FieldSchema.ORDER;
import static ua.com.fielden.platform.web_api.FieldSchema.isPropertyField;
import static ua.com.fielden.platform.web_api.GraphQLCommon.unwrapNamedType;
import static ua.com.fielden.platform.web_api.GraphQLScalars.*;
import static ua.com.fielden.platform.web_api.RootEntityUtils.validateDuplicateFields;

/// Validates a GraphQL [aggregation][EntityAggregation] query.
///
public class EntityAggregationValidator {

    public static final String
            ERR_NON_PROPERTY_IN_AGGREGATION = "Field [%s] cannot be selected in an aggregation query, as it is not a property.",
            ERR_COLLECTIONAL_IN_AGGREGATION = "Field [%s] cannot be selected in an aggregation query, as it is collectional.",
            ERR_ORDER_IN_AGGREGATION = "Field [%s] cannot be ordered in an aggregation query.",
            ERR_NON_NUMERIC_AGGREGATE = "Field [%s] cannot be summed or averaged, as it is not numeric.",
            ERR_NOTHING_TO_COMPUTE = "Nothing to compute: select [count] or at least one property to group by or aggregate.";

    /// The aggregates that apply only to fields of [#NUMERIC_GRAPHQL_TYPES].
    ///
    private static final Set<String> NUMERIC_AGGREGATES = Set.of(Fields.sum.name(), Fields.avg.name());

    private static final Set<String> NUMERIC_GRAPHQL_TYPES = Stream.of(GraphQLInt, GraphQLLong, GraphQLBigDecimal, GraphQLMoney)
            .map(GraphQLScalarType::getName)
            .collect(toSet());

    /// Validates the fields selected under the aggregation root field of `environment`, at any depth.
    ///
    public static List<String> validate(final DataFetchingEnvironment environment, final GraphQLCommon common) {
        final var aggFields = environment.getSelectionSet().getImmediateFields();
        final Stream<String> nothingToComputeError = aggFields.stream().anyMatch(aggField -> isComputed(aggField, common))
                ? Stream.empty()
                : Stream.of(ERR_NOTHING_TO_COMPUTE);
        return concat(validateDuplicateFields(common.allSelectedFields(environment), common),
                      aggFields.stream().flatMap(aggField -> validate(aggField, aggField.getSelectionSet(), aggField.getName())),
                      nothingToComputeError)
                .toList();
    }

    /// Whether `aggField`, a field of an aggregation entity type, is `count` or has fields selected under it.
    ///
    private static boolean isComputed(final SelectedField aggField, final GraphQLCommon common) {
        return aggField.getName().equals(Fields.count.name()) || !common.terminalFields(aggField.getSelectionSet()).isEmpty();
    }

    /// Validates the fields of `selectionSet`, which is at `path` under aggregation field `aggField`.
    /// The fields under a field for a collectional property are not validated, as that field is itself an error.
    ///
    private static Stream<String> validate(
            final SelectedField aggField,
            final DataFetchingFieldSelectionSet selectionSet,
            final String path)
    {
        return selectionSet.getImmediateFields().stream()
                .flatMap(field -> {
                    final var fieldPath = path + "." + field.getName();
                    if (!isPropertyField(field)) {
                        return Stream.of(ERR_NON_PROPERTY_IN_AGGREGATION.formatted(fieldPath));
                    }
                    if (isList(unwrapNonNull(field.getType()))) {
                        return Stream.of(ERR_COLLECTIONAL_IN_AGGREGATION.formatted(fieldPath));
                    }
                    final Stream<String> orderError = field.getArguments().get(ORDER) != null
                            ? Stream.of(ERR_ORDER_IN_AGGREGATION.formatted(fieldPath))
                            : Stream.empty();
                    final Stream<String> nonNumericError = NUMERIC_AGGREGATES.contains(aggField.getName())
                                                           && unwrapNamedType(field.getType()) instanceof GraphQLScalarType scalar
                                                           && !NUMERIC_GRAPHQL_TYPES.contains(scalar.getName())
                            ? Stream.of(ERR_NON_NUMERIC_AGGREGATE.formatted(fieldPath))
                            : Stream.empty();
                    return concat(orderError, nonNumericError, validate(aggField, field.getSelectionSet(), fieldPath));
                });
    }

    private EntityAggregationValidator() {}

}
