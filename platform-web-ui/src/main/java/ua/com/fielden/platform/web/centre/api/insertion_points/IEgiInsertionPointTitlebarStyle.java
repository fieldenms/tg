package ua.com.fielden.platform.web.centre.api.insertion_points;

import ua.com.fielden.platform.entity.AbstractEntity;

/// A contract to style the EGI title bar.
/// It is available only after the EGI is specified to be shown as an insertion point with [IEgiInsertionPoint#asInsertionPoint(String)] or [IEgiInsertionPoint#asInsertionPoint()].
///
/// Styling is optional.
/// It is followed by the height of the EGI together with its title bar, which is required (see [IEgiInsertionPointHeight]).
///
public interface IEgiInsertionPointTitlebarStyle<T extends AbstractEntity<?>> extends IEgiInsertionPointHeight<T> {

    /// Specifies the styles to be applied to the EGI title bar.
    /// They apply to the title bar only, not to the EGI.
    ///
    /// @param style CSS declarations, e.g. `"background-color: var(--paper-grey-700)"`; it must not be blank
    ///
    IEgiInsertionPointHeight<T> withTitlebarStyle(final String style);

}
