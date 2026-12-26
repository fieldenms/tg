package ua.com.fielden.platform.web.centre.api.resultset.summary;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.HomeSummary;
import ua.com.fielden.platform.web.centre.api.resultset.IResultSetBuilder5WithPropAction;

/**
 * A contract for declaring summary expression as part of Entity Centres.
 *
 * @author TG Team
 *
 * @param <T>
 */
public interface IWithSummary<T extends AbstractEntity<?>> extends  IResultSetBuilder5WithPropAction<T> {

    /**
     * Adds a summary expression to be computed and displayed underneath a corresponding property column in the grid EGI representation.
     * The provided <code>alias</code> can be used to refer to the summary property to specify card layouts.
     * <p>
     * A summary is provided only to users who may read the property of its column, whatever properties the expression refers to.
     * So an expression with a property that is guarded by a security token should be declared for the column with that property.
     *
     * @param alias -- a proper Java field name that is used during the generation of summary property.
     * @param expression -- a valid Entity Expression Language summary expression.
     * @param titleAndDesc -- title and description that are used during summary expression visualisation, where title is separated from description by a colon.
     * @return
     */
    IWithSummary<T> withSummary(final String alias, final String expression, final String titleAndDesc);


    /**
     * The same as {@link #withSummary(String, String, String)}, but for numeric expressions that benefit from having explicit {@code precision} and {@code scale}.
     */
    IWithSummary<T> withSummary(final String alias, final String expression, final String titleAndDesc, final int precision, final int scale);

    /// Marks the summary that has just been declared as one to show on the Home card of the menu item that opens this centre.
    ///
    /// A Home card shows the marked summaries in the order of their declaration.
    /// If a centre marks none, its card shows the first summaries, up to [HomeSummary#MAX_UNMARKED].
    /// Mark summaries where the first ones do not represent the centre.
    ///
    /// This method should directly follow the declaration of a summary.
    /// It fails if no summary has been declared for the current property.
    ///
    IWithSummary<T> showOnHome();
}
