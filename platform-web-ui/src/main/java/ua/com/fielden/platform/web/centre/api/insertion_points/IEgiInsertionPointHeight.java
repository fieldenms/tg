package ua.com.fielden.platform.web.centre.api.insertion_points;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.api.resultset.IResultSetBuilder1jFitBehaviour;

/// A contract to specify the height of the EGI together with its title bar.
/// It is available only after the EGI is specified to be shown as an insertion point with [IEgiInsertionPoint#asInsertionPoint(String)] or [IEgiInsertionPoint#asInsertionPoint()],
/// and after its style, if specified with [IEgiInsertionPointTitlebarStyle#withTitlebarStyle(String)].
///
/// The height is required for the EGI shown as an insertion point: other insertion points, alternative views and the completion of the entity centre configuration are available only after it.
///
public interface IEgiInsertionPointHeight<T extends AbstractEntity<?>> {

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
    IInsertionPointsAndAlternativeViews<T> withHeight(final String height);

}
