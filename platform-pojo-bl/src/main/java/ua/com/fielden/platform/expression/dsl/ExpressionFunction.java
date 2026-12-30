package ua.com.fielden.platform.expression.dsl;

import ua.com.fielden.platform.expression.EgTokenCategory;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static ua.com.fielden.platform.expression.dsl.ValueKind.*;

/// Functions of the Expression Language, as they are described to users.
/// The names of the constants are the names of the functions.
///
enum ExpressionFunction {
    SUM("value", Set.of(NUMBER), "Number", "The sum of values.", "SUM(qty)"),
    AVG("value", Set.of(NUMBER), "Number", "The average of values.", "AVG(qty)"),
    MIN("value", Set.of(NUMBER, DATE, TEXT), "As the value", "The smallest of values, or the earliest of dates.", "MIN(date)"),
    MAX("value", Set.of(NUMBER, DATE, TEXT), "As the value", "The largest of values, or the latest of dates.", "MAX(date)"),
    COUNT("value", EnumSet.allOf(ValueKind.class), "Integer", "The number of different values. COUNT(SELF) is the number of entities.", "COUNT(SELF)"),
    YEAR("date", Set.of(DATE), "Integer", "The year of a date.", "YEAR(NOW)"),
    MONTH("date", Set.of(DATE), "Integer", "The month of a date, from 1 to 12.", "MONTH(NOW)"),
    DAY("date", Set.of(DATE), "Integer", "The day of the month of a date.", "DAY(NOW)"),
    HOUR("date", Set.of(DATE), "Integer", "The hour of a date.", "HOUR(NOW)"),
    MINUTE("date", Set.of(DATE), "Integer", "The minute of a date.", "MINUTE(NOW)"),
    SECOND("date", Set.of(DATE), "Integer", "The second of a date.", "SECOND(NOW)"),
    YEARS("later, earlier", Set.of(DATE), "Integer", "The number of years between two dates. The later date comes first.", "YEARS(NOW, date)"),
    MONTHS("later, earlier", Set.of(DATE), "Integer", "The number of months between two dates. The later date comes first.", "MONTHS(NOW, date)"),
    DAYS("later, earlier", Set.of(DATE), "Integer", "The number of days between two dates. The later date comes first.", "DAYS(NOW, date)"),
    HOURS("later, earlier", Set.of(DATE), "Integer", "The number of hours between two dates. The later date comes first.", "HOURS(NOW, date)"),
    MINUTES("later, earlier", Set.of(DATE), "Integer", "The number of minutes between two dates. The later date comes first.", "MINUTES(NOW, date)"),
    SECONDS("later, earlier", Set.of(DATE), "Integer", "The number of seconds between two dates. The later date comes first.", "SECONDS(NOW, date)"),
    UPPER("text", Set.of(TEXT), "Text", "The text in upper case.", "UPPER(\"abc\")"),
    LOWER("text", Set.of(TEXT), "Text", "The text in lower case.", "LOWER(\"ABC\")");

    final String parameters;
    /// The kinds of values that each of the parameters accepts.
    final Set<ValueKind> accepts;
    final String type;
    final String description;
    final String example;

    ExpressionFunction(final String parameters, final Set<ValueKind> accepts, final String type, final String description, final String example) {
        this.parameters = parameters;
        this.accepts = accepts;
        this.type = type;
        this.description = description;
        this.example = example;
    }

    /// Determines whether the function can return a value of one of `kinds`.
    ///
    boolean canReturn(final Set<ValueKind> kinds) {
        return switch (this) {
            case MIN, MAX -> accepts.stream().anyMatch(kinds::contains);
            case UPPER, LOWER -> kinds.contains(TEXT);
            default -> kinds.contains(NUMBER);
        };
    }

    static Optional<ExpressionFunction> of(final EgTokenCategory category) {
        return Arrays.stream(values()).filter(function -> function.name().equals(category.name())).findFirst();
    }

}
