package ua.com.fielden.platform.web_api.fields;

import graphql.GraphQLContext;
import graphql.schema.CoercingParseValueException;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDateTime;
import org.junit.Test;
import ua.com.fielden.platform.sample.domain.TgWebApiEntity;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web_api.IWebApi;

import java.util.Date;
import java.util.Locale;
import java.util.Map;

import static org.junit.Assert.*;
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