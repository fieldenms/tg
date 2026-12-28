package ua.com.fielden.platform.expression.dsl;

import ua.com.fielden.platform.expression.EgTokenCategory;

import java.util.Arrays;
import java.util.Optional;

/// Functions of the Expression Language, as they are described to users.
/// The names of the constants are the names of the functions.
///
enum ExpressionFunction {
    SUM("value", "Number", "The sum of values.", "SUM(qty)"),
    AVG("value", "Number", "The average of values.", "AVG(qty)"),
    MIN("value", "As the value", "The smallest of values, or the earliest of dates.", "MIN(date)"),
    MAX("value", "As the value", "The largest of values, or the latest of dates.", "MAX(date)"),
    COUNT("value", "Integer", "The number of different values. COUNT(SELF) is the number of entities.", "COUNT(SELF)"),
    YEAR("date", "Integer", "The year of a date.", "YEAR(NOW)"),
    MONTH("date", "Integer", "The month of a date, from 1 to 12.", "MONTH(NOW)"),
    DAY("date", "Integer", "The day of the month of a date.", "DAY(NOW)"),
    HOUR("date", "Integer", "The hour of a date.", "HOUR(NOW)"),
    MINUTE("date", "Integer", "The minute of a date.", "MINUTE(NOW)"),
    SECOND("date", "Integer", "The second of a date.", "SECOND(NOW)"),
    YEARS("later, earlier", "Integer", "The number of years between two dates. The later date comes first.", "YEARS(NOW, '2001-12-31')"),
    MONTHS("later, earlier", "Integer", "The number of months between two dates. The later date comes first.", "MONTHS(NOW, '2001-12-31')"),
    DAYS("later, earlier", "Integer", "The number of days between two dates. The later date comes first.", "DAYS(NOW, '2001-12-31')"),
    HOURS("later, earlier", "Integer", "The number of hours between two dates. The later date comes first.", "HOURS(NOW, '2001-12-31')"),
    MINUTES("later, earlier", "Integer", "The number of minutes between two dates. The later date comes first.", "MINUTES(NOW, '2001-12-31')"),
    SECONDS("later, earlier", "Integer", "The number of seconds between two dates. The later date comes first.", "SECONDS(NOW, '2001-12-31')"),
    UPPER("text", "Text", "The text in upper case.", "UPPER(\"abc\")"),
    LOWER("text", "Text", "The text in lower case.", "LOWER(\"ABC\")");

    final String parameters;
    final String type;
    final String description;
    final String example;

    ExpressionFunction(final String parameters, final String type, final String description, final String example) {
        this.parameters = parameters;
        this.type = type;
        this.description = description;
        this.example = example;
    }

    static Optional<ExpressionFunction> of(final EgTokenCategory category) {
        return Arrays.stream(values()).filter(function -> function.name().equals(category.name())).findFirst();
    }

}
