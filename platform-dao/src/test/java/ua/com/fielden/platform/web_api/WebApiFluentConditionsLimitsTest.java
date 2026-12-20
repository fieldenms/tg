package ua.com.fielden.platform.web_api;

import org.junit.Test;
import ua.com.fielden.platform.sample.domain.TgCategory;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static java.util.Collections.nCopies;
import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.web_api.GraphQLCommon.graphQlTypeNameForCondEntity;
import static ua.com.fielden.platform.web_api.GraphQLCommon.rootFieldName;
import static ua.com.fielden.platform.web_api.GraphQLCommon.rootFieldNameForAggEntity;
import static ua.com.fielden.platform.web_api.EntityCondValidator.*;
import static ua.com.fielden.platform.web_api.WebApiUtils.*;

/// Test for the limits on conditions given through argument `where` of root fields.
///
/// Conditions are formed on property `parent` of [TgCategory], whose type is [TgCategory] itself, so that a property path can have any length.
/// A condition that exceeds a limit fails the root field that contains it.
/// Each limit is therefore tested by a pair of conditions of the same shape: one at the limit, which is accepted, and one past it, which fails its root field.
///
public class WebApiFluentConditionsLimitsTest extends AbstractDaoTestCase {

    private static final int
            MAX_PROP_PATH_LEN = DEFAULT_PARAMETERS.maxPropPathLen(),
            MAX_CONNECTIVE_DEPTH = DEFAULT_PARAMETERS.maxConnectiveDepth(),
            MAX_ATOMIC_CONDITIONS = DEFAULT_PARAMETERS.maxAtomicConditions(),
            MAX_VALUES_IN_LISTS = DEFAULT_PARAMETERS.maxValuesInList();

    /// A condition on property `key`, which forms a property path of length 1, and is one atomic condition.
    ///
    private static final String KEY_EQ = "{cond: {key: {eq: \"C\"}}}";

    /// A condition with two operators on property `key`, which is two atomic conditions.
    ///
    private static final String KEY_NE_AND_NOT_LIKE = "{cond: {key: {ne: \"C\", notLike: \"C*\"}}}";

    /// A condition with `isNull` on entity-typed property `parent`.
    ///
    private static final String PARENT_IS_NOT_NULL = "{cond: {parent: {isNull: false}}}";

    private final IWebApi webApi = getInstance(IWebApi.class);

    private final String
            root = rootFieldName(TgCategory.class),
            aggRoot = rootFieldNameForAggEntity(TgCategory.class);

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Length of property paths
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void a_property_path_may_be_as_long_as_the_maximum_but_no_longer() {
        assertNoErrors(query(keyCond(MAX_PROP_PATH_LEN)));
        assertRootFieldFails(query(keyCond(MAX_PROP_PATH_LEN + 1)), root);
    }

    @Test
    public void the_property_tested_with_isNull_counts_towards_the_length_of_its_path() {
        assertNoErrors(query(isNullCond(MAX_PROP_PATH_LEN)));
        assertRootFieldFails(query(isNullCond(MAX_PROP_PATH_LEN + 1)), root);
    }

    @Test
    public void connectives_between_properties_do_not_count_towards_the_length_of_a_property_path() {
        assertNoErrors(query(keyCondThroughConnectives(MAX_PROP_PATH_LEN)));
        assertRootFieldFails(query(keyCondThroughConnectives(MAX_PROP_PATH_LEN + 1)), root);
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Nesting of connectives
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void connectives_may_be_nested_as_deep_as_the_maximum_but_no_deeper() {
        assertNoErrors(query(inConnectives(MAX_CONNECTIVE_DEPTH, KEY_EQ)));
        assertRootFieldFails(query(inConnectives(MAX_CONNECTIVE_DEPTH + 1, KEY_EQ)), root);
    }

    @Test
    public void sibling_conditions_do_not_add_to_the_nesting_of_each_other() {
        final var deepest = inConnectives(MAX_CONNECTIVE_DEPTH - 1, KEY_EQ);
        final var tooDeep = inConnectives(MAX_CONNECTIVE_DEPTH, KEY_EQ);
        assertNoErrors(query("{and: [%1$s, %1$s]}".formatted(deepest)));
        assertNoErrors(query("{or: [%1$s, %1$s]}".formatted(deepest)));
        assertRootFieldFails(query("{and: [%s, %s]}".formatted(deepest, tooDeep)), root);
    }

    @Test
    public void connectives_in_a_condition_on_an_entity_typed_property_add_to_the_nesting() {
        final var outer = MAX_CONNECTIVE_DEPTH / 2;
        assertNoErrors(query(inConnectives(outer, onParents(1, inConnectives(MAX_CONNECTIVE_DEPTH - outer, KEY_EQ)))));
        assertRootFieldFails(query(inConnectives(outer, onParents(1, inConnectives(MAX_CONNECTIVE_DEPTH - outer + 1, KEY_EQ)))), root);
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Number of atomic conditions
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void a_where_may_contain_as_many_atomic_conditions_as_the_maximum_but_no_more() {
        assertNoErrors(query(orOf(nCopies(MAX_ATOMIC_CONDITIONS, KEY_EQ))));
        assertRootFieldFails(query(orOf(nCopies(MAX_ATOMIC_CONDITIONS + 1, KEY_EQ))), root);
    }

    @Test
    public void each_operator_of_a_value_condition_is_an_atomic_condition() {
        assertNoErrors(query(orOf(nCopies(MAX_ATOMIC_CONDITIONS / 2, KEY_NE_AND_NOT_LIKE))));
        assertRootFieldFails(query(orOf(nCopies(MAX_ATOMIC_CONDITIONS / 2 + 1, KEY_NE_AND_NOT_LIKE))), root);
    }

    @Test
    public void isNull_on_an_entity_typed_property_is_an_atomic_condition() {
        assertNoErrors(query(orOf(nCopies(MAX_ATOMIC_CONDITIONS, PARENT_IS_NOT_NULL))));
        assertRootFieldFails(query(orOf(nCopies(MAX_ATOMIC_CONDITIONS + 1, PARENT_IS_NOT_NULL))), root);
    }

    @Test
    public void an_operator_whose_value_is_null_is_not_an_atomic_condition() {
        assertNoErrors(query(orOf(nCopies(MAX_ATOMIC_CONDITIONS, "{cond: {key: {eq: \"C\", ne: null}}}"))));
    }

    @Test
    public void atomic_conditions_are_counted_across_the_whole_where() {
        final var outer = orOf(nCopies(MAX_ATOMIC_CONDITIONS / 2, KEY_EQ));
        final var inner = MAX_ATOMIC_CONDITIONS - MAX_ATOMIC_CONDITIONS / 2;
        assertNoErrors(query(andOf(outer, onParents(1, orOf(nCopies(inner, KEY_EQ))))));
        assertRootFieldFails(query(andOf(outer, onParents(1, orOf(nCopies(inner + 1, KEY_EQ))))), root);
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Number of values in lists
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void an_in_or_notIn_list_may_hold_as_many_values_as_the_maximum_but_no_more() {
        assertNoErrors(query(keyValuesCond("in", MAX_VALUES_IN_LISTS)));
        assertRootFieldFails(query(keyValuesCond("in", MAX_VALUES_IN_LISTS + 1)), root);

        assertNoErrors(query(keyValuesCond("notIn", MAX_VALUES_IN_LISTS)));
        assertRootFieldFails(query(keyValuesCond("notIn", MAX_VALUES_IN_LISTS + 1)), root);
    }

    @Test
    public void values_are_counted_across_all_in_and_notIn_lists_of_a_where() {
        final var outer = keyValuesCond("in", MAX_VALUES_IN_LISTS / 2);
        final var inner = MAX_VALUES_IN_LISTS - MAX_VALUES_IN_LISTS / 2;
        assertNoErrors(query(andOf(outer, onParents(1, keyValuesCond("notIn", inner)))));
        assertRootFieldFails(query(andOf(outer, onParents(1, keyValuesCond("notIn", inner + 1)))), root);
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Reporting
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void a_total_that_exceeds_its_maximum_is_reported_once() {
        assertThat(errorMessage(query(orOf(nCopies(MAX_ATOMIC_CONDITIONS + 10, KEY_EQ))), root))
                .containsOnlyOnce(ERR_TOO_MANY_ATOMIC_CONDITIONS.formatted(MAX_ATOMIC_CONDITIONS));
        assertThat(errorMessage(query(orOf(nCopies(3, keyValuesCond("in", MAX_VALUES_IN_LISTS / 2 + 1)))), root))
                .containsOnlyOnce(ERR_TOO_MANY_VALUES_IN_LISTS.formatted(MAX_VALUES_IN_LISTS));
    }

    @Test
    public void every_limit_that_is_exceeded_is_reported() {
        final var where = andOf(keyCond(MAX_PROP_PATH_LEN + 1),
                                inConnectivesOf("not", MAX_CONNECTIVE_DEPTH, KEY_EQ),
                                orOf(nCopies(MAX_ATOMIC_CONDITIONS, KEY_EQ)),
                                keyValuesCond("in", MAX_VALUES_IN_LISTS + 1));
        assertThat(errorMessage(query(where), root))
                .contains(ERR_PROPERTY_PATH_TOO_LONG.formatted("and." + "cond.parent.".repeat(MAX_PROP_PATH_LEN) + "cond.key", MAX_PROP_PATH_LEN),
                          ERR_NESTING_TOO_DEEP.formatted("not", MAX_CONNECTIVE_DEPTH),
                          ERR_TOO_MANY_ATOMIC_CONDITIONS.formatted(MAX_ATOMIC_CONDITIONS),
                          ERR_TOO_MANY_VALUES_IN_LISTS.formatted(MAX_VALUES_IN_LISTS));
    }

    @Test
    public void a_connective_nested_too_deep_does_not_affect_the_nesting_of_the_conditions_after_it() {
        for (final var connective : List.of("and", "or", "not")) {
            final var tooDeep = inConnectivesOf(connective, MAX_CONNECTIVE_DEPTH, KEY_EQ);
            final var deepest = inConnectivesOf(connective, MAX_CONNECTIVE_DEPTH - 1, KEY_EQ);
            assertThat(errorMessage(query(andOf(tooDeep, deepest)), root))
                    .as(connective)
                    .isEqualTo(errorMessage(query(andOf(tooDeep, KEY_EQ)), root));
        }
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Scope of limits
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void limits_apply_to_aggregation_root_fields() {
        assertNoErrors(aggQuery(keyCond(MAX_PROP_PATH_LEN)));
        assertRootFieldFails(aggQuery(keyCond(MAX_PROP_PATH_LEN + 1)), aggRoot);

        assertNoErrors(aggQuery(inConnectives(MAX_CONNECTIVE_DEPTH, KEY_EQ)));
        assertRootFieldFails(aggQuery(inConnectives(MAX_CONNECTIVE_DEPTH + 1, KEY_EQ)), aggRoot);

        assertNoErrors(aggQuery(orOf(nCopies(MAX_ATOMIC_CONDITIONS, KEY_EQ))));
        assertRootFieldFails(aggQuery(orOf(nCopies(MAX_ATOMIC_CONDITIONS + 1, KEY_EQ))), aggRoot);

        assertNoErrors(aggQuery(keyValuesCond("in", MAX_VALUES_IN_LISTS)));
        assertRootFieldFails(aggQuery(keyValuesCond("in", MAX_VALUES_IN_LISTS + 1)), aggRoot);
    }

    @Test
    public void limits_apply_to_where_given_as_a_variable() {
        final var query = "query($w: %s) {%s(where: $w){key}}".formatted(graphQlTypeNameForCondEntity(TgCategory.class), root);

        assertNoErrors(webApi.execute(input(query, Map.of("w", keyCondValue(MAX_PROP_PATH_LEN)))));
        assertRootFieldFails(webApi.execute(input(query, Map.of("w", keyCondValue(MAX_PROP_PATH_LEN + 1)))), root);

        assertNoErrors(webApi.execute(input(query, Map.of("w", keyValuesCondValue("in", MAX_VALUES_IN_LISTS)))));
        assertRootFieldFails(webApi.execute(input(query, Map.of("w", keyValuesCondValue("in", MAX_VALUES_IN_LISTS + 1)))), root);
    }

    @Test
    public void a_condition_that_exceeds_a_limit_fails_only_the_root_field_that_contains_it() {
        final var result = webApi.execute(input("{valid: %1$s(where: %2$s){key} invalid: %1$s(where: %3$s){key}}"
                                                .formatted(root, keyCond(MAX_PROP_PATH_LEN), keyCond(MAX_PROP_PATH_LEN + 1))));
        assertThat(errors(result)).singleElement().satisfies(error -> assertThat(pathOf(error)).isEqualTo(List.of("invalid")));
        assertThat(data(result)).containsEntry("valid", List.of()).containsEntry("invalid", null);
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Utilities
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    /// A condition on property path `parent.….parent.key` of length `len`.
    ///
    private static String keyCond(final int len) {
        return onParents(len - 1, KEY_EQ);
    }

    /// [#keyCond] as a value of a variable.
    ///
    private static Map<String, Object> keyCondValue(final int len) {
        Map<String, Object> result = Map.of("cond", Map.of("key", Map.of("eq", "C")));
        for (int i = 1; i < len; i++) {
            result = Map.of("cond", Map.of("parent", result));
        }
        return result;
    }

    /// A condition on property `key` with operator `op` and a list of `n` values.
    ///
    private static String keyValuesCond(final String op, final int n) {
        return "{cond: {key: {%s: [%s]}}}".formatted(op, values(n).map(v -> "\"" + v + "\"").collect(joining(", ")));
    }

    /// [#keyValuesCond] as a value of a variable.
    ///
    private static Map<String, Object> keyValuesCondValue(final String op, final int n) {
        return Map.of("cond", Map.of("key", Map.of(op, values(n).toList())));
    }

    private static Stream<String> values(final int n) {
        return IntStream.range(0, n).mapToObj(i -> "V" + i);
    }

    /// A condition that tests property path `parent.….parent` of length `len` with `isNull`.
    ///
    private static String isNullCond(final int len) {
        return onParents(len - 1, "{cond: {parent: {isNull: true}}}");
    }

    /// [#keyCond] with `and`, `or` and `not` between the first three properties of the path.
    ///
    private static String keyCondThroughConnectives(final int len) {
        return "{and: [{cond: {parent: {or: [{cond: {parent: {not: %s}}}]}}}]}".formatted(keyCond(len - 2));
    }

    /// Condition `cond` on the entity at the end of property path `parent.….parent` of length `n`.
    ///
    private static String onParents(final int n, final String cond) {
        var result = cond;
        for (int i = 0; i < n; i++) {
            result = "{cond: {parent: %s}}".formatted(result);
        }
        return result;
    }

    /// Condition `cond` nested in `n` connectives: `and`, `or` and `not` in turn, from the innermost.
    ///
    private static String inConnectives(final int n, final String cond) {
        var result = cond;
        for (int i = 0; i < n; i++) {
            result = switch (i % 3) {
                case 0 -> "{and: [%s]}".formatted(result);
                case 1 -> "{or: [%s]}".formatted(result);
                default -> "{not: %s}".formatted(result);
            };
        }
        return result;
    }

    /// Condition `cond` nested in `n` instances of `connective`, which is `and`, `or` or `not`.
    ///
    private static String inConnectivesOf(final String connective, final int n, final String cond) {
        var result = cond;
        for (int i = 0; i < n; i++) {
            result = connective.equals("not") ? "{not: %s}".formatted(result) : "{%s: [%s]}".formatted(connective, result);
        }
        return result;
    }

    private static String andOf(final String... conds) {
        return "{and: [%s]}".formatted(String.join(", ", conds));
    }

    private static String orOf(final List<String> conds) {
        return "{or: [%s]}".formatted(String.join(", ", conds));
    }

    private Map<String, Object> query(final String where) {
        return webApi.execute(input("{%s(where: %s){key}}".formatted(root, where)));
    }

    private Map<String, Object> aggQuery(final String where) {
        return webApi.execute(input("{%s(where: %s){count}}".formatted(aggRoot, where)));
    }

    /// The message of the error for the root field under `responseKey`.
    ///
    private static String errorMessage(final Map<String, Object> result, final String responseKey) {
        return errors(result).stream()
                .filter(error -> List.of(responseKey).equals(pathOf(error)))
                .map(error -> (String) ((Map<?, ?>) error).get("message"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No error for root field [%s] in %s.".formatted(responseKey, errors(result))));
    }

    private static Object pathOf(final Object error) {
        return ((Map<?, ?>) error).get("path");
    }

    private static void assertNoErrors(final Map<String, Object> result) {
        final var errors = errors(result);
        assertThat(errors).as(errors.toString()).isEmpty();
    }

    /// Asserts that the root field under `responseKey` failed with an error, and so returned no data.
    ///
    private static void assertRootFieldFails(final Map<String, Object> result, final String responseKey) {
        assertThat(errors(result)).anySatisfy(error -> assertThat(pathOf(error)).isEqualTo(List.of(responseKey)));
        assertThat(data(result)).containsEntry(responseKey, null);
    }

}
