package ua.com.fielden.platform.expression.dsl;

import org.junit.Test;
import ua.com.fielden.platform.domaintree.testing.MasterEntity;
import ua.com.fielden.platform.domaintree.testing.UnionEntityForIncludedPropertiesLogic;
import ua.com.fielden.platform.dsl.*;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.expression.ast.AstNode;
import ua.com.fielden.platform.reflection.Reflector;
import ua.com.fielden.platform.reflection.test_entities.EntityWithPropertiesOfActivatableTypes;
import ua.com.fielden.platform.sample.domain.*;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.dsl.DslTokenKind.*;
import static ua.com.fielden.platform.expression.dsl.AbstractExpressionSupport.*;

public class AbstractExpressionSupportTest {

    private static final String VEHICLE = "Tg Vehicle";

    private final Support support = new Support(TgVehicle.class);

    // ---------------------------------------- Analysis ----------------------------------------

    @Test
    public void correct_expressions_have_no_problems() {
        for (final var text : List.of("price.amount + 1", "lastFuelUsage.qty * 2", "SUM(price) / COUNT(SELF)", "active = TRUE && initDate <> NULL",
                                      "CASE WHEN price > 1 THEN \"a\" ELSE \"b\" END", "DAYS(NOW, initDate) > 3", "initDate > '2001-12-31 23:59:59'")) {
            assertEquals(text, List.of(), problems(text));
        }
    }

    @Test
    public void blank_text_has_neither_problems_nor_tokens() {
        for (final var text : List.of("", " ", " \r\n\t")) {
            assertEquals(new DslAnalysis(List.of(), List.of()), analyse(text));
        }
    }

    @Test
    public void tokens_have_kinds_and_ranges_without_the_whitespace_around_them() {
        assertEquals(List.of(token(1, 6, NAME), token(9, 10, OPERATOR), token(11, 14, FUNCTION), token(14, 15, OPERATOR), token(15, 18, NUMBER), token(18, 19, OPERATOR)),
                     analyse(" price\r\n + SUM(2.5) ").tokens());
        assertEquals(List.of(token(0, 4, KEYWORD), token(5, 9, KEYWORD), token(10, 13, STRING), token(14, 15, OPERATOR), token(16, 28, STRING)),
                     analyse("CASE WHEN \"a\" > '2001-12-31'").tokens());
    }

    @Test
    public void tokens_after_unrecognised_characters_are_found() {
        assertEquals(List.of(token(0, 1, NUMBER), token(4, 5, NUMBER), token(8, 13, NAME)), analyse("1 # 2 # price").tokens());
        assertEquals(List.of(problem(2, 3, ERR_UNKNOWN_CHARACTER.formatted("#")), problem(6, 7, ERR_UNKNOWN_CHARACTER.formatted("#"))), problems("1 # 2 # price"));
    }

    @Test
    public void all_unknown_properties_are_found_and_similar_ones_suggested() {
        assertEquals(List.of(new DslProblem(new DslRange(0, 5), ERR_UNKNOWN_PROPERTY.formatted("prise", VEHICLE), "price"),
                             new DslProblem(new DslRange(8, 18), ERR_UNKNOWN_PROPERTY.formatted("modle", VEHICLE), "model.make"),
                             new DslProblem(new DslRange(21, 30), ERR_UNKNOWN_PROPERTY.formatted("mke", "“model”"), "model.make"),
                             problem(33, 39, ERR_UNKNOWN_PROPERTY.formatted("foobar", VEHICLE))),
                     problems("prise + modle.make + model.mke + foobar"));
    }

    @Test
    public void unknown_properties_and_a_mistake_in_syntax_are_found_together() {
        assertEquals(List.of(problem(0, 6, ERR_UNKNOWN_PROPERTY.formatted("foobar", VEHICLE)), problem(7, 8, ERR_INCOMPLETE)), problems("foobar +"));
    }

    @Test
    public void properties_that_users_cannot_see_are_reported_as_unknown_and_neither_offered_nor_suggested() {
        for (final var name : List.of("invisibleProp", "ignoreProp")) {
            assertEquals(List.of(problem(0, name.length(), ERR_UNKNOWN_PROPERTY.formatted(name, "Master Entity"))),
                         new Support(MasterEntity.class).analyse(null, "expression", name).problems());
        }

        // This property is persistent, but invisible.
        final var personSupport = new Support(TgPerson.class);
        assertTrue(Reflector.isPropertyPersistent(TgPerson.class, "user"));
        assertFalse(offeredProperties(TgPerson.class).contains("user"));
        assertEquals(List.of(problem(0, 4, ERR_UNKNOWN_PROPERTY.formatted("user", "Tg Person"))), personSupport.analyse(null, "expression", "user").problems());
        assertEquals(List.of(problem(0, 4, ERR_UNKNOWN_PROPERTY.formatted("usen", "Tg Person"))), personSupport.analyse(null, "expression", "usen").problems());
    }

    @Test
    public void only_persistent_and_calculated_properties_of_persistent_entities_are_offered() {
        final var offered = offeredProperties(EntityWithPropertiesOfActivatableTypes.class);
        assertTrue(offered.containsAll(List.of("category", "author", "calcCategory", "calcAuthor")));
        assertTrue(Stream.of("plainCategory", "plainAuthor", "categoryCrit", "authorCrit").noneMatch(offered::contains));

        final var offeredForVehicle = offeredProperties(TgVehicle.class);
        assertTrue("One-2-one associations are calculated.", offeredForVehicle.contains("finDetails"));
        assertTrue(Stream.of("fuelUsages", "vehicleFuelUsages", "fuelTypeCrit", "datePeriod").noneMatch(offeredForVehicle::contains));
    }

    @Test
    public void properties_of_synthetic_and_union_entities_are_offered_except_for_selection_criteria() {
        assertEquals(List.of("cost", "countAll", "qty"), offeredProperties(TeAverageFuelUsage.class));
        assertEquals(List.of("fuelType", "wagonSlot", "workshop"), offeredProperties(TgBogieLocation.class));
    }

    @Test
    public void common_property_of_a_union_entity_can_be_used_if_queries_can_use_it_in_all_members() {
        // Property `key` is persistent in the members, but its type is not supported by the language.
        assertEquals(List.of(problem(0, 3, ERR_INVALID_VALUE)), new Support(TgUnion.class).analyse(null, "expression", "key").problems());
        // Property `commonProp` is plain in the members.
        assertEquals(List.of(problem(0, 10, ERR_UNUSABLE_PROPERTY.formatted("commonProp"))),
                     new Support(UnionEntityForIncludedPropertiesLogic.class).analyse(null, "expression", "commonProp").problems());
    }

    @Test
    public void properties_that_queries_cannot_use_are_reported_and_nothing_is_offered_after_them() {
        assertEquals(List.of(problem(4, 18, ERR_UNUSABLE_PROPERTY.formatted("fuelUsages"))), problems("SUM(fuelUsages.qty)"));
        assertEquals(List.of(problem(0, 10, ERR_UNUSABLE_PROPERTY.formatted("datePeriod"))), problems("datePeriod"));
        assertEquals(List.of(), complete("fuelUsages.|"));
        assertEquals("Collections of synthetic entities cannot be used either.",
                     List.of(problem(4, 18, ERR_UNUSABLE_PROPERTY.formatted("fuelUsages"))),
                     new Support(TgReVehicleWithHighPrice.class).analyse(null, "expression", "SUM(fuelUsages.qty)").problems());

        final var support = new Support(EntityWithPropertiesOfActivatableTypes.class);
        assertEquals(List.of(problem(0, 18, ERR_UNUSABLE_PROPERTY.formatted("plainCategory"))), support.analyse(null, "expression", "plainCategory.desc").problems());
        assertEquals(List.of(), support.complete(null, "expression", "plainCategory.", 14));
        assertFalse(support.complete(null, "expression", "category.", 9).isEmpty());
    }

    @Test
    public void words_and_characters_of_other_languages_are_replaced() {
        assertEquals(List.of(new DslProblem(new DslRange(10, 13), ERR_WORD_FOR_OPERATOR, "&&")), problems("price > 1 and price < 3"));
        assertEquals(List.of(new DslProblem(new DslRange(10, 12), ERR_WORD_FOR_OPERATOR, "||")), problems("price > 1 OR price < 3"));
        assertEquals(List.of(new DslProblem(new DslRange(10, 11), ERR_WORD_FOR_OPERATOR, "&&")), problems("price > 1 & price < 3"));
        assertEquals(List.of(new DslProblem(new DslRange(10, 11), ERR_WORD_FOR_OPERATOR, "||")), problems("price > 1 | price < 3"));
        assertEquals(List.of(new DslProblem(new DslRange(6, 8), ERR_UNKNOWN_CHARACTER.formatted("!="), "<>")), problems("price != 1"));
        assertEquals(List.of(new DslProblem(new DslRange(6, 8), ERR_UNKNOWN_CHARACTER.formatted("=="), "=")), problems("price == 1"));
    }

    @Test
    public void unknown_functions_are_found_and_similar_ones_suggested() {
        assertEquals(List.of(new DslProblem(new DslRange(0, 4), ERR_UNKNOWN_FUNCTION.formatted("SUMM"), "SUM")), problems("SUMM(price)"));
        assertEquals(List.of(problem(0, 6, ERR_UNKNOWN_FUNCTION.formatted("foobar"))), problems("foobar(price)"));
    }

    @Test
    public void literals_that_cannot_be_recognised_are_described() {
        assertEquals(List.of(problem(4, 8, ERR_UNCLOSED_TEXT)), problems("1 + \"abc"));
        assertEquals(List.of(problem(4, 8, ERR_UNCLOSED_DATE)), problems("1 + '200"));
        assertEquals(List.of(problem(0, 9, ERR_INVALID_DATE)), problems("'2020-13' = 1"));
        assertEquals(List.of(problem(0, 6, ERR_INCOMPLETE_NAME)), problems("model."));
        assertEquals(List.of(problem(0, 10, ERR_NUMBER_TOO_LARGE)), problems("2147483648 + 1"));
        assertEquals(List.of(), problems("2147483647 + 1"));
        assertEquals(List.of(problem(0, 4, ERR_SELF_OUTSIDE_COUNT)), problems("SELF"));
    }

    @Test
    public void mistakes_in_syntax_are_reported_where_the_text_stops_making_sense() {
        assertEquals(List.of(problem(11, 12, ERR_INCOMPLETE)), problems("MAX(price) > "));
        assertEquals(List.of(problem(4, 5, ERR_UNCLOSED_BRACKET)), problems("1 + (price + (2 + 3)"));
        assertEquals(List.of(problem(5, 6, ERR_UNEXPECTED.formatted(")"))), problems("1 + 2)"));
        assertEquals(List.of(problem(12, 16, ERR_UNEXPECTED.formatted("THEN"))), problems("CASE WHEN 1 THEN 2 END"));
        assertEquals(List.of(problem(10, 11, ERR_INCOMPLETE)), problems("CASE WHEN 1"));
    }

    @Test
    public void mistakes_in_meaning_are_reported() {
        assertEquals(List.of(problem(6, 7, ERR_INAPPLICABLE.formatted("+"))), problems("price + \"a\""));
        assertEquals(List.of(problem(6, 11, ERR_INVALID_VALUE)), problems("UPPER(price)"));
        assertEquals(List.of(problem(11, 12, ERR_INCOMPATIBLE_LEVELS)), problems("SUM(price) + price"));
    }

    @Test
    public void value_that_is_not_a_date_is_reported_where_a_function_expects_a_date() {
        assertEquals(List.of(problem(10, 15, ERR_DATE_EXPECTED)), problems("DAYS(NOW, price)"));
        assertEquals(List.of(problem(5, 10, ERR_DATE_EXPECTED)), problems("DAYS(price, NOW)"));
        assertEquals(List.of(problem(10, 22, ERR_DATE_EXPECTED)), problems("DAYS(NOW, \"2001-12-31\")"));
        assertEquals("The operator is of the whole argument.", List.of(problem(16, 17, ERR_DATE_EXPECTED)), problems("DAYS(NOW, price + 1)"));
        assertEquals(List.of(problem(5, 10, ERR_DATE_EXPECTED)), problems("YEAR(price)"));
        assertEquals("The mistake is inside the argument.", List.of(problem(16, 17, ERR_INAPPLICABLE.formatted("+"))), problems("DAYS(NOW, price + \"a\")"));
    }

    @Test(timeout = 10_000)
    public void nesting_is_limited() {
        assertEquals(List.of(), problems("(".repeat(MAX_NESTING) + "1" + ")".repeat(MAX_NESTING)));
        assertEquals(List.of(problem(MAX_NESTING, MAX_NESTING + 1, ERR_TOO_DEEPLY_NESTED)), problems("(".repeat(20_000)));
        final var cases = "CASE WHEN 1 > 2 THEN ";
        assertEquals(List.of(problem(cases.length() * MAX_NESTING, cases.length() * MAX_NESTING + 4, ERR_TOO_DEEPLY_NESTED)), problems(cases.repeat(500)));
    }

    @Test
    public void number_of_problems_is_limited() {
        assertEquals(MAX_PROBLEMS, problems("# ".repeat(1000)).size());
        assertEquals(MAX_PROBLEMS, problems("foobar + ".repeat(1000) + "1").size());
    }

    @Test
    public void names_are_neither_checked_nor_offered_without_a_context() {
        final var support = new Support(null);
        assertEquals(List.of(), support.analyse(null, "expression", "foobar + 1").problems());
        assertEquals(List.of(problem(7, 8, ERR_INCOMPLETE)), support.analyse(null, "expression", "foobar +").problems());
        assertEquals(List.of("SUM("), texts(support.complete(null, "expression", "sum", 3)));
    }

    @Test
    public void additional_check_applies_to_correct_expressions_only() {
        final var support = new Support(TgVehicle.class) {
            @Override
            protected Optional<String> check(final AstNode expression, final AbstractEntity<?> entity, final CharSequence property) {
                return Optional.of("%s of %s".formatted(expression.getType().getSimpleName(), property));
            }
        };
        assertEquals(List.of(problem(1, 6, "Integer of expression")), support.analyse(null, "expression", " 1 + 2 ").problems());
        assertEquals(List.of(problem(2, 3, ERR_INCOMPLETE)), support.analyse(null, "expression", "1 +").problems());
    }

    // ---------------------------------------- Completion ----------------------------------------

    @Test
    public void names_that_start_with_the_typed_text_come_first_followed_by_those_that_contain_it() {
        assertEquals(List.of("price", "constValueProp", "purchasePrice", "sumOfPrices"), texts(complete("pr|")));
        assertEquals(List.of("price", "constValueProp", "purchasePrice", "sumOfPrices"), texts(complete("1 + PR|")));
    }

    @Test
    public void properties_are_found_by_their_titles() {
        assertEquals(List.of("desc"), texts(complete("descript|")));
    }

    @Test
    public void dotted_name_is_replaced_up_to_the_next_dot() {
        assertEquals(List.of("model.make", "model.makeModelsCount"), texts(complete("1 + model.ma|")));
        assertEquals(List.of(new DslRange(4, 12)), ranges(complete("1 + model.ma|")));
        assertEquals(List.of(new DslRange(4, 14)), ranges(complete("1 + model.ma|ke + 2")));
        assertEquals(List.of(new DslRange(0, 5)), ranges(complete("mod|el.make")));
        assertEquals(List.of("price.amount"), texts(complete("price.|")));
        assertEquals(List.of(), complete("foobar.|"));
    }

    @Test
    public void property_completion_has_a_type_and_a_description() {
        assertEquals(new DslCompletion(new DslRange(0, 8), "sumOfPrices", PROPERTY_KIND).withType("Money").withDescription("Sum of prices. Sum of price.amount and purchasePrice.amount."),
                     complete("sumOfPri|").getFirst());
    }

    @Test
    public void function_completion_opens_a_bracket_unless_there_is_one() {
        final var completion = complete("AVG|").getFirst();
        assertEquals("AVG(", completion.text());
        assertEquals("AVG(value)", completion.label());
        assertEquals(FUNCTION, completion.kind().colouredAs());
        assertEquals(Optional.of("AVG(qty)"), completion.example());
        assertEquals(List.of("AVG"), texts(complete("AV| (price)")));
    }

    @Test
    public void keyword_completion_replaces_the_typed_text() {
        assertEquals(List.of("CASE"), texts(complete("1 + cas|")));
        assertEquals(List.of(new DslRange(4, 7)), ranges(complete("1 + cas|")));
    }

    @Test
    public void nothing_is_offered_inside_literals_and_numbers() {
        for (final var text : List.of("\"pr|", "\"pr|\"", "'20|", "12|", "0|", ".|", "price..|")) {
            assertEquals(text, List.of(), complete(text));
        }
        assertFalse(complete("\"a\" + pr|").isEmpty());
    }

    @Test
    public void every_offered_property_is_accepted_by_the_language() {
        for (final var type : List.of(TgVehicle.class, TgFuelUsage.class, TgPerson.class, TeAverageFuelUsage.class, TgBogieLocation.class)) {
            final var support = new Support(type);
            final var names = offeredProperties(type);
            assertFalse(names.isEmpty());
            names.forEach(name -> assertEquals(name, List.of(), support.analyse(null, "expression", name).problems()));
        }
    }

    @Test
    public void every_offered_function_and_its_example_are_known_to_the_language() {
        final var support = new Support(TgFuelUsage.class);
        for (final var completion : complete("|")) {
            if (completion.kind().equals(FUNCTION_KIND)) {
                assertEquals(completion.label(), List.of(), support.analyse(null, "expression", completion.example().orElseThrow()).problems());
            }
        }
    }

    // ---------------------------------------- Helpers ----------------------------------------

    private DslAnalysis analyse(final String text) {
        return support.analyse(null, "expression", text);
    }

    private List<DslProblem> problems(final String text) {
        return analyse(text).problems();
    }

    private static List<String> offeredProperties(final Class<? extends AbstractEntity<?>> type) {
        return texts(new Support(type).complete(null, "expression", "", 0).stream().filter(completion -> completion.kind().equals(PROPERTY_KIND)).toList());
    }

    /// Returns completions at `|` in `textWithCaret`.
    ///
    private List<DslCompletion> complete(final String textWithCaret) {
        final int caret = textWithCaret.indexOf('|');
        return support.complete(null, "expression", textWithCaret.substring(0, caret) + textWithCaret.substring(caret + 1), caret);
    }

    private static List<String> texts(final List<DslCompletion> completions) {
        return completions.stream().map(DslCompletion::text).toList();
    }

    private static List<DslRange> ranges(final List<DslCompletion> completions) {
        return completions.stream().map(DslCompletion::range).distinct().toList();
    }

    private static DslProblem problem(final int start, final int end, final String message) {
        return new DslProblem(new DslRange(start, end), message);
    }

    private static DslToken token(final int start, final int end, final DslTokenKind kind) {
        return new DslToken(new DslRange(start, end), kind);
    }

    private static class Support extends AbstractExpressionSupport<AbstractEntity<?>> {
        private final Class<? extends AbstractEntity<?>> type;

        Support(final Class<? extends AbstractEntity<?>> type) {
            this.type = type;
        }

        @Override
        protected Optional<Class<? extends AbstractEntity<?>>> contextType(final AbstractEntity<?> entity, final CharSequence property) {
            return Optional.ofNullable(type);
        }
    }

}
