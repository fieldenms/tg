package ua.com.fielden.platform.web_api.fields;

import graphql.GraphQLContext;
import graphql.schema.CoercingParseValueException;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDateTime;
import org.junit.Test;
import ua.com.fielden.platform.sample.domain.TgAuthor;
import ua.com.fielden.platform.sample.domain.TgAuthorship;
import ua.com.fielden.platform.sample.domain.TgPersonName;
import ua.com.fielden.platform.sample.domain.TgWebApiEntity;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web_api.IWebApi;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.serialisation.jackson.DefaultValueContract.isUtc;
import static ua.com.fielden.platform.test_utils.TestUtils.withTimeZone;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.CollectionUtil.linkedMapOf;
import static ua.com.fielden.platform.utils.CollectionUtil.listOf;
import static ua.com.fielden.platform.web_api.GraphQLScalars.GraphQLDate;
import static ua.com.fielden.platform.web_api.GraphQLScalars.createDateRepr;
import static ua.com.fielden.platform.web_api.WebApiUtils.*;

/**
 * Test for GraphQL Web API implementation for Date fields, their arguments with literals and variables.
 * 
 * @author TG Team
 *
 */
public class WebApiDateFieldTest extends AbstractDaoTestCase {
    private final IWebApi webApi = getInstance(IWebApi.class);
    private final IDates dates = getInstance(IDates.class);

    private static final DateTimeZone SYDNEY = DateTimeZone.forID("Australia/Sydney");

    private final DateTime date1Instant = new DateTime(2020, 2, 10, 0, 0);
    private final DateTime date2Instant = new DateTime(2020, 2, 15, 0, 0);
    private final DateTime date3Instant = new DateTime(2020, 2, 20, 0, 0);
    private final Map<String, Object> date1 = createDateRepr(date1Instant.toDate());
    private final Map<String, Object> date2 = createDateRepr(date2Instant.toDate());
    private final Map<String, Object> date3 = createDateRepr(date3Instant.toDate());
    
    private void createDateEntities() {
        save(new_(TgWebApiEntity.class, "VEH1").setDateProp(date1Instant.toDate()));
        save(new_(TgWebApiEntity.class, "VEH2").setDateProp(date2Instant.toDate()));
        save(new_(TgWebApiEntity.class, "VEH3").setDateProp(date3Instant.toDate()));
    }
    
    @Test
    public void date_prop_returns() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("{tgWebApiEntity{key dateProp}}"));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_left_null_argument_literal() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("{tgWebApiEntity (where: {cond: {dateProp: {ge: null}}}) {key dateProp}}"));

        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_right_null_argument_literal() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("{tgWebApiEntity(where: {cond: {dateProp: {le: null}}}){key dateProp}}"));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_left_non_empty_argument_literal() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("{tgWebApiEntity(where: {cond: {dateProp: {ge: \"2020-02-12\"}}}){key dateProp}}"));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_right_non_empty_argument_literal() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("{tgWebApiEntity(where: {cond: {dateProp: {le: 20200218}}}){key dateProp}}"));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_left_argument_variable() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("query($val:Date){tgWebApiEntity(where: {cond: {dateProp: {ge: $val}}}){key dateProp}}"));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_right_argument_variable() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("query($val:Date){tgWebApiEntity(where: {cond: {dateProp: {le: $val}}}){key dateProp}}"));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_left_null_argument_variable() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("query($val:Date){tgWebApiEntity(where: {cond: {dateProp: {ge: $val}}}){key dateProp}}", linkedMapOf(t2("val", null))));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_right_null_argument_variable() {
        createDateEntities();

        final Map<String, Object> result = webApi.execute(input("""
            query($val:Date) {
                tgWebApiEntity (where: {cond: {dateProp: {le: $val}}})
                {key dateProp}
            }""",
            linkedMapOf(t2("val", null))));

        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
                t2("tgWebApiEntity", listOf(
                        linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                        linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                        linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
                ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_left_non_empty_argument_variable() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("query($val:Date){tgWebApiEntity(where: {cond: {dateProp: {ge: $val}}}){key dateProp}}", linkedMapOf(t2("val", "2020-02-12"))));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2)),
                linkedMapOf(t2("key", "VEH3"), t2("dateProp", date3))
            ))
        )), result);
    }
    
    @Test
    public void date_prop_returns_with_right_non_empty_argument_variable() {
        createDateEntities();
        
        final Map<String, Object> result = webApi.execute(input("query($val:Date){tgWebApiEntity(where: {cond: {dateProp: {le: $val}}}){key dateProp}}", linkedMapOf(t2("val", 20200218))));

        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("tgWebApiEntity", listOf(
                linkedMapOf(t2("key", "VEH1"), t2("dateProp", date1)),
                linkedMapOf(t2("key", "VEH2"), t2("dateProp", date2))
            ))
        )), result);
    }

    @Test
    public void date_time_that_occurs_twice_in_the_time_zone_denotes_the_earlier_instant() {
        final var earlier = new DateTime(2025, 4, 6, 2, 30, DateTimeZone.forOffsetHours(11));
        final var later = new DateTime(2025, 4, 6, 2, 30, DateTimeZone.forOffsetHours(10));
        assertEquals("2025-04-06 02:30 should occur twice in Sydney.",
                     earlier.withZone(SYDNEY).toLocalDateTime(), later.withZone(SYDNEY).toLocalDateTime());

        withJodaDefaultTimeZone(SYDNEY, () -> {
            assertEquals(SYDNEY, dates.timeZone());
            assertEquals(earlier.toDate(), parseDate("2025-04-06 02:30"));
        });
    }

    @Test
    public void date_time_that_does_not_exist_in_the_time_zone_is_rejected() {
        assertTrue("2025-10-05 02:30 should not exist in Sydney.", SYDNEY.isLocalDateTimeGap(new LocalDateTime(2025, 10, 5, 2, 30)));

        withJodaDefaultTimeZone(SYDNEY, () -> {
            assertEquals(SYDNEY, dates.timeZone());
            assertEquals(new DateTime(2025, 10, 5, 3, 30, SYDNEY).toDate(), parseDate("2025-10-05 03:30"));
            assertThrows(CoercingParseValueException.class, () -> parseDate("2025-10-05 02:30"));
        });
    }

    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::
    // : Conditions on UTC properties
    // ::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::

    @Test
    public void conditions_on_ordinary_and_UTC_properties_compare_instants() {
        inSydney(() -> {
            createAuthors();
            for (final var prop : List.of("dob", "utcDob")) {
                assertAuthors("{cond: {%s: {eq: \"2020-06-01 10:00\"}}}".formatted(prop), "SECOND");
                assertAuthors("{cond: {%s: {ne: \"2020-06-01 10:00\"}}}".formatted(prop), "FIRST", "THIRD");
                assertAuthors("{cond: {%s: {lt: \"2020-06-01 10:00\"}}}".formatted(prop), "FIRST");
                assertAuthors("{cond: {%s: {le: \"2020-06-01 10:00\"}}}".formatted(prop), "FIRST", "SECOND");
                assertAuthors("{cond: {%s: {gt: \"2020-06-01 10:00\"}}}".formatted(prop), "THIRD");
                assertAuthors("{cond: {%s: {ge: \"2020-06-01 10:00\"}}}".formatted(prop), "SECOND", "THIRD");
                assertAuthors("{cond: {%s: {ge: \"2020-06-01 09:30\", lt: \"2020-06-01 10:30\"}}}".formatted(prop), "SECOND");
            }
        });
    }

    @Test
    public void ordinary_and_UTC_properties_can_be_tested_for_a_missing_value() {
        inSydney(() -> {
            createAuthors();
            for (final var prop : List.of("dob", "utcDob")) {
                assertAuthors("{cond: {%s: {isNull: true}}}".formatted(prop), "UNKNOWN");
                assertAuthors("{cond: {%s: {isNull: false}}}".formatted(prop), "FIRST", "SECOND", "THIRD");
                assertAuthors("{cond: {%s: {eq: null}}}".formatted(prop), "FIRST", "SECOND", "THIRD", "UNKNOWN");
            }
        });
    }

    @Test
    public void dates_given_as_variables_are_compared_with_ordinary_and_UTC_properties_as_instants() {
        inSydney(() -> {
            createAuthors();
            for (final var prop : List.of("dob", "utcDob")) {
                assertThat(surnames(webApi.execute(input("query($date: Date) {tgAuthor(where: {cond: {%s: {eq: $date}}}) {surname}}".formatted(prop),
                                                         Map.of("date", "2020-06-01 10:00")))))
                        .as(prop)
                        .containsExactly("SECOND");
                assertThat(surnames(webApi.execute(input("query($where: TgAuthor_Cond) {tgAuthor(where: $where) {surname}}",
                                                         Map.of("where", Map.of("cond", Map.of(prop, Map.of("eq", "2020-06-01 10:00"))))))))
                        .as(prop)
                        .containsExactly("SECOND");
            }
        });
    }

    @Test
    public void conditions_on_ordinary_and_UTC_properties_of_a_referenced_entity_compare_instants() {
        inSydney(() -> {
            createAuthors().forEach(author -> save(new_composite(TgAuthorship.class, author, "Book by " + author.getSurname())));
            for (final var prop : List.of("dob", "utcDob")) {
                final var result = webApi.execute(input(
                        "{tgAuthorship(where: {cond: {author: {cond: {%s: {le: \"2020-06-01 10:00\"}}}}}) {title}}".formatted(prop)));
                assertThat(errors(result)).isEmpty();
                assertThat(rows(result, "tgAuthorship")).as(prop)
                        .extracting(row -> row.get("title"))
                        .containsExactlyInAnyOrder("Book by FIRST", "Book by SECOND");
            }
        });
    }

    @Test
    public void conditions_of_aggregation_queries_on_ordinary_and_UTC_properties_compare_instants() {
        inSydney(() -> {
            createAuthors();
            for (final var prop : List.of("dob", "utcDob")) {
                final var result = webApi.execute(input("{tgAuthor_agg(where: {cond: {%s: {le: \"2020-06-01 10:00\"}}}) {count}}".formatted(prop)));
                assertThat(errors(result)).isEmpty();
                assertThat(rows(result, "tgAuthor_agg")).as(prop).containsExactly(Map.of("count", 2));
            }
        });
    }

    @Test
    public void a_condition_on_a_UTC_property_compares_instants_around_a_daylight_saving_transition() {
        inSydney(() -> {
            // The date-time of this instant in UTC, 2025-10-04 17:30, precedes the transition in Sydney at 2025-10-05 02:00.
            final var instant = new DateTime(2025, 10, 5, 4, 30, SYDNEY);
            assertNotEquals("The offset is expected to change between the date-times of the instant in UTC and in Sydney.",
                            SYDNEY.getOffset(instant), SYDNEY.getOffset(new DateTime(2025, 10, 4, 17, 30, SYDNEY)));

            createAuthor("SPRING", instant);
            assertAuthors("{cond: {dob: {eq: \"2025-10-05 04:30\"}}}", "SPRING");
            assertAuthors("{cond: {utcDob: {eq: \"2025-10-05 04:30\"}}}", "SPRING");
        });
    }

    /// Creates authors whose properties `dob` and `utcDob` have the same value: three born an hour apart, at 09:00, 10:00 and 11:00 in Sydney, and one with no value.
    ///
    /// All of them were born within a period shorter than the offset of Sydney from UTC, so a condition that is off by the offset matches other authors.
    ///
    private List<TgAuthor> createAuthors() {
        assertFalse("[dob] is expected to be an ordinary property.", isUtc(TgAuthor.class, "dob"));
        assertTrue("[utcDob] is expected to be a UTC property.", isUtc(TgAuthor.class, "utcDob"));

        final var second = new DateTime(2020, 6, 1, 10, 0, SYDNEY);
        final var first = second.minusHours(1);
        final var third = second.plusHours(1);
        assertTrue("The dates are expected to span less than the offset from UTC.", third.getMillis() - first.getMillis() < SYDNEY.getOffset(second));

        return List.of(createAuthor("FIRST", first),
                       createAuthor("SECOND", second),
                       createAuthor("THIRD", third),
                       createAuthor("UNKNOWN", null));
    }

    private TgAuthor createAuthor(final String surname, final DateTime born) {
        final var date = born == null ? null : born.toDate();
        final var name = save(new_(TgPersonName.class, "NAME OF " + surname));
        final var author = save(new_composite(TgAuthor.class, name, surname, null).setDob(date).setUtcDob(date));
        assertEquals(date, author.getDob());
        assertEquals(date, author.getUtcDob());
        return author;
    }

    private void assertAuthors(final String where, final String... expectedSurnames) {
        assertThat(surnames(webApi.execute(input("{tgAuthor(where: %s) {surname}}".formatted(where)))))
                .as(where)
                .containsExactlyInAnyOrder(expectedSurnames);
    }

    private static List<Object> surnames(final Map<String, Object> result) {
        assertThat(errors(result)).isEmpty();
        return rows(result, "tgAuthor").stream().map(row -> row.get("surname")).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(final Map<String, Object> result, final String rootField) {
        return (List<Map<String, Object>>) data(result).get(rootField);
    }

    /// Runs `action` with the time zone of the server set to Sydney, whose offset from UTC is never zero, regardless of the time zone of the machine.
    /// Both Joda and the JVM have to agree on it: the former is used to interpret and convert dates, and the latter to bind them as query parameters.
    ///
    private void inSydney(final Runnable action) {
        withJodaDefaultTimeZone(SYDNEY, () -> withTimeZone(SYDNEY.toTimeZone(), () -> {
            assertEquals(SYDNEY, dates.timeZone());
            assertEquals(SYDNEY.getID(), TimeZone.getDefault().getID());
            action.run();
        }));
    }

    /// Runs `action` with Joda's default time zone set to `timeZone`.
    ///
    private static void withJodaDefaultTimeZone(final DateTimeZone timeZone, final Runnable action) {
        final var original = DateTimeZone.getDefault();
        DateTimeZone.setDefault(timeZone);
        try {
            action.run();
        } finally {
            DateTimeZone.setDefault(original);
        }
    }

    private static Date parseDate(final String input) {
        return (Date) GraphQLDate.getCoercing().parseValue(input, GraphQLContext.getDefault(), Locale.getDefault());
    }

}