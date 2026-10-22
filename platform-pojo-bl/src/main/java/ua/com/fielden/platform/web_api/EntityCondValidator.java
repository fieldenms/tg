package ua.com.fielden.platform.web_api;

import graphql.schema.DataFetchingEnvironment;
import graphql.schema.GraphQLInputObjectType;
import ua.com.fielden.platform.web_api.FluentConditions.Operator;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static java.util.Optional.ofNullable;
import static ua.com.fielden.platform.web_api.FluentConditions.AND;
import static ua.com.fielden.platform.web_api.FluentConditions.NOT;
import static ua.com.fielden.platform.web_api.FluentConditions.OR;
import static ua.com.fielden.platform.web_api.FluentConditions.WHERE;

/// Validates the value of argument [FluentConditions#WHERE] of a root field against the limits on conditions, as represented by [Parameters]:
///
/// An operator whose value is `null` imposes no condition, so it is not an atomic condition.
///
/// The result of a validation is a list of errors, which is empty if all conditions are valid.
///
public class EntityCondValidator extends FluentConditions.AbstractEntityCondVisitor<EntityCondValidator.Result> {

    public static final String
            ERR_PROPERTY_PATH_TOO_LONG = "Property path [%s] exceeds the maximum length of %s.",
            ERR_NESTING_TOO_DEEP = "Maximum nesting depth exceeded by `%s`: %s.",
            ERR_TOO_MANY_ATOMIC_CONDITIONS = "The number of atomic conditions exceeds the maximum of %s.",
            ERR_TOO_MANY_VALUES_IN_LISTS = "The total number of values in `in` and `notIn` lists exceeds the maximum of %s.";

    /// Parameters of condition validation.
    ///
    /// @param maxPropPathLen  maximum length of a property path referenced in a condition
    /// @param maxConnectiveDepth  maximum depth of nesting for `and`, `or` and `not`
    /// @param maxAtomicConditions  maximum total number of atomic conditions
    /// @param maxValuesInList  maximum total number of values in the `in` and `notIn` lists
    ///
    public record Parameters (int maxPropPathLen, int maxConnectiveDepth, int maxAtomicConditions, int maxValuesInList) {}

    public static final Parameters DEFAULT_PARAMETERS = new Parameters(10, 10, 200, 1000);

    /// The errors found in a part of the value, and the totals counted over that part.
    ///
    record Result (List<String> errors, long atomicConds, long valuesInLists) {
        static Result error(final String error) {
            return new Result(List.of(error), 0, 0);
        }
    }

    /// Validates the value of argument [FluentConditions#WHERE], if it is given.
    ///
    /// @param env  environment associated with a root entity field that has argument [FluentConditions#WHERE]
    /// @return  errors for the limits that the value exceeds
    ///
    public static List<String> validate(
            final DataFetchingEnvironment env,
            final GraphQLCommon common,
            final Parameters parameters)
    {
        return ofNullable(env.<Map<String, Object>>getArgument(WHERE))
                .map(object -> new EntityCondValidator((GraphQLInputObjectType) env.getFieldDefinition().getArgument(WHERE).getType(), common, parameters)
                                    .validate(object))
                .orElseGet(List::of);
    }

    private static final Set<String> CONNECTIVES = Set.of(AND, OR, NOT);

    private final Parameters parameters;

    /// @param rootCondType root entity condition type whose object will be processed by this visitor
    ///
    private EntityCondValidator(
            final GraphQLInputObjectType rootCondType,
            final GraphQLCommon common,
            final Parameters parameters)
    {
        super(rootCondType, common);
        this.parameters = parameters;
    }

    /// Walks the whole value, and then compares the totals counted over it with their maximums.
    ///
    private List<String> validate(final Map<String, Object> object) {
        final var result = rootEntityCond(object);
        return Stream.of(result.errors(),
                         checkTotal(result.atomicConds(), parameters.maxAtomicConditions(), ERR_TOO_MANY_ATOMIC_CONDITIONS),
                         checkTotal(result.valuesInLists(), parameters.maxValuesInList(), ERR_TOO_MANY_VALUES_IN_LISTS))
                .flatMap(Collection::stream)
                .toList();
    }

    @Override
    Result stringCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    Result booleanCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    Result intCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    Result longCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    Result bigDecimalCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    Result moneyCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    Result dateCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    Result hyperlinkCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    Result colourCond(final Map<String, Object> object, final CharSequence path) {
        return valueCond(object, path);
    }

    @Override
    public Result combine(final Stream<Result> rs) {
        final var errors = new ArrayList<String>();
        long atomicConds = 0;
        long valuesInLists = 0;
        for (final var it = rs.iterator(); it.hasNext(); ) {
            final var r = it.next();
            errors.addAll(r.errors());
            atomicConds = addSaturated(atomicConds, r.atomicConds(), parameters.maxAtomicConditions());
            valuesInLists = addSaturated(valuesInLists, r.valuesInLists(), parameters.maxValuesInList());
        }
        return new Result(errors, atomicConds, valuesInLists);
    }

    @Override
    public Result or(final List<Map<String, Object>> list, final CharSequence path) {
        return connective(OR, path, () -> combine(list.stream().map(obj -> entityCond(obj, path))));
    }

    @Override
    public Result and(final List<Map<String, Object>> list, final CharSequence path) {
        return connective(AND, path, () -> combine(list.stream().map(obj -> entityCond(obj, path))));
    }

    @Override
    public Result not(final Map<String, Object> object, final CharSequence path) {
        return connective(NOT, path, () -> entityCond(object, path));
    }

    /// Visits the operands of the connective at `path`, unless the connective is nested deeper than the maximum.
    ///
    private Result connective(final String connective, final CharSequence path, final Supplier<Result> visitOperands) {
        return connectiveDepth(path) > parameters.maxConnectiveDepth()
               ? Result.error(ERR_NESTING_TOO_DEEP.formatted(connective, parameters.maxConnectiveDepth()))
               : visitOperands.get();
    }

    /// The number of connectives on `path`, which are its elements named `and`, `or` and `not`, except properties so named.
    ///
    private int connectiveDepth(final CharSequence path) {
        return typedPath(rootCondType(), path)
                .count(t2 -> CONNECTIVES.contains(t2._2()) && !common().isCondEntityCondType(t2._1()));
    }

    @Override
    public Result isNull(final boolean value, final CharSequence path) {
        return new Result(validatePath(path), 1, 0);
    }

    /// Counts the atomic conditions of value condition `object` and the values in its lists, and validates the length of its property path.
    ///
    private Result valueCond(final Map<String, Object> object, final CharSequence path) {
        return new Result(validatePath(path),
                          // `get` over `containsKey` to exclude operators whose value is null, which result in empty conditions.
                          Arrays.stream(Operator.values()).filter(op -> object.get(op.name()) != null).count(),
                          (long) sizeOfList(object, Operator.in) + sizeOfList(object, Operator.notIn));
    }

    private List<String> validatePath(final CharSequence path) {
        final var len = typedPath(rootCondType(), path)
                .filter(t2 -> common().isCondEntityCondType(t2._1()))
                .length();
        return len > parameters.maxPropPathLen()
                ? List.of(ERR_PROPERTY_PATH_TOO_LONG.formatted(path, parameters.maxPropPathLen()))
                : List.of();
    }

    private static int sizeOfList(final Map<String, Object> object, final Operator op) {
        return object.get(op.name()) instanceof List<?> list ? list.size() : 0;
    }

    /// Adds `n` to `count`, but no further than one above `max`, which is enough to tell whether a total exceeds `max`.
    /// For non-negative `count` and `n`, the result does not overflow, however large they are.
    ///
    private static long addSaturated(final long count, final long n, final int max) {
        final long bound = max + 1L;
        return n >= bound - count ? bound : count + n;
    }

    private static List<String> checkTotal(final long total, final int max, final String errTemplate) {
        return total > max ? List.of(errTemplate.formatted(max)) : List.of();
    }

}
