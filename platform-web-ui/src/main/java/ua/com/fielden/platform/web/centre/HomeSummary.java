package ua.com.fielden.platform.web.centre;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.types.tuples.T2;
import ua.com.fielden.platform.web.centre.api.EntityCentreConfig;
import ua.com.fielden.platform.web.centre.api.EntityCentreConfig.SummaryPropDef;
import ua.com.fielden.platform.web.centre.api.resultset.summary.IWithSummary;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.Optional.ofNullable;
import static org.apache.commons.lang3.StringUtils.containsIgnoreCase;
import static ua.com.fielden.platform.criteria.generator.impl.CriteriaReflector.getCriteriaTitleAndDesc;

/// A summary of an entity centre, as it is shown on the Home card of the menu item that opens the centre.
///
/// Its label consists of `maybeColumnTitle`, if present, followed by `title`, e.g. *Cost Received* and *Sum*.
/// The parts are separate, so that a client can style them differently.
/// This record is the only place that determines which summaries are shown and how they are labelled.
///
/// @param alias  the name of the summary property
/// @param maybeColumnTitle  the title of the column that the summary belongs to;
///                          it is empty if `title` is sufficient on its own, which is the case for the number of all records, and for a summary whose title already names its column
/// @param title  the title of the summary itself
/// @param maybeDesc  the description of the summary, to be shown as a tooltip
///
public record HomeSummary(String alias, Optional<String> maybeColumnTitle, String title, Optional<String> maybeDesc) {

    /// The maximum number of summaries shown for a centre that marks none of its summaries with [IWithSummary#showOnHome()].
    ///
    public static final int MAX_UNMARKED = 3;

    /// Returns the summaries of a centre to be shown on its Home card, in the order of their declaration.
    /// These are the marked summaries, or the first [#MAX_UNMARKED] ones if none is marked.
    ///
    /// Only the summaries of accessible columns are considered, because a centre shows no summaries for the other ones.
    ///
    /// @param isColumnAccessible  tests a property, where an empty string stands for the entity itself
    ///
    static <T extends AbstractEntity<?>> List<HomeSummary> homeSummaries(final EntityCentreConfig<T> config, final Class<T> entityType, final Predicate<String> isColumnAccessible) {
        final var summaries = config.streamSummaries().filter(columnAndSummary -> isColumnAccessible.test(columnAndSummary._1)).toList();
        final var marked = summaries.stream().filter(columnAndSummary -> columnAndSummary._2.markedForHome).toList();
        return (marked.isEmpty() ? summaries.stream().limit(MAX_UNMARKED) : marked.stream())
                .map(columnAndSummary -> mkHomeSummary(columnAndSummary, entityType))
                .toList();
    }

    private static HomeSummary mkHomeSummary(final T2<String, SummaryPropDef> columnAndSummary, final Class<?> entityType) {
        final var summary = columnAndSummary._2;
        return new HomeSummary(
                summary.alias,
                summary.isCountOfAllRecords() ? empty() : of(getCriteriaTitleAndDesc(entityType, columnAndSummary._1).getKey()).filter(columnTitle -> !containsIgnoreCase(summary.title, columnTitle)),
                summary.title,
                ofNullable(summary.desc).map(String::strip));
    }

}
