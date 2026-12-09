package ua.com.fielden.platform.web.centre.api.resultset;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.api.resultset.layout.ICollapsedCardLayoutConfig;

/// A contract to specify the height of the EGI together with its title bar.
/// It is available only after the EGI is specified to be shown as an insertion point with [IResultSetBuilder5aEgiInsertionPoint#asInsertionPoint(String)] or [IResultSetBuilder5aEgiInsertionPoint#asInsertionPoint()],
/// and after its style, if specified with [IResultSetBuilder5bTitlebarStyle#withTitlebarStyle(String)].
///
/// The height is required for the EGI shown as an insertion point: the rest of the result set configuration is available only after it.
///
public interface IResultSetBuilder5cEgiInsertionPointHeight<T extends AbstractEntity<?>> {

    /// Specifies the height of the EGI together with its title bar.
    /// The EGI is laid out within this height the same way as within the entity centre, according to its own height settings (e.g., [IResultSetBuilder1jFitBehaviour#fitToHeight()]).
    ///
    /// A percentage is not relative to the visible area of the entity centre, as the containers of insertion points take the height of their content.
    /// A height relative to the viewport (e.g., `"60vh"`) follows the height of the browser window instead.
    ///
    /// The user can change the height by resizing, and reset it back to the specified one.
    ///
    /// @param height a CSS height, e.g. `"400px"`, `"60vh"`; it must not be blank
    ///
    ICollapsedCardLayoutConfig<T> withHeight(final String height);

}
