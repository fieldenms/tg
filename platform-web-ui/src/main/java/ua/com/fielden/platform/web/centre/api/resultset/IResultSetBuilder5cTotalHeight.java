package ua.com.fielden.platform.web.centre.api.resultset;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.api.resultset.layout.ICollapsedCardLayoutConfig;

/// A contract to specify the height of the EGI together with its title bar.
/// It is available only after the title bar is specified with one of the `withTitleBar` methods of [IResultSetBuilder5aTitleBar],
/// and after its style, if specified with [IResultSetBuilder5bTitleBarStyle#withTitleBarStyle(String)].
///
/// The height is required for the EGI with a title bar: the rest of the result set configuration is available only after it.
///
public interface IResultSetBuilder5cTotalHeight<T extends AbstractEntity<?>> {

    /// Specifies the height of the EGI together with its title bar.
    /// The EGI is laid out within this height the same way as within the entity centre, according to its own height settings (e.g., [IResultSetBuilder1jFitBehaviour#fitToHeight()]).
    ///
    /// The user can change the height by resizing, and reset it back to the specified one.
    ///
    /// @param height a CSS height, e.g. `"400px"`, `"50%"`; it must not be blank
    ///
    ICollapsedCardLayoutConfig<T> withTotalHeight(final String height);

}
