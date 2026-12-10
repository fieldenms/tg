package ua.com.fielden.platform.web.centre.api.insertion_points;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.api.alternative_view.IAlternativeView;

/// A contract to show the EGI of an entity centre as an insertion point, which has a title bar.
/// It is available after the rest of the result set configuration (e.g., actions, query enhancer, fetch provider and summary card layout),
/// right before other insertion points ([IInsertionPoints]) and alternative views ([IAlternativeView]).
///
/// The EGI shown as an insertion point has the same capabilities as other insertion points with a title bar:
/// - resize – drag the resizer to change the height, double tap to reset it to the one specified with [IEgiInsertionPointHeight#withHeight(String)];
/// - maximise / restore, minimise and detach;
/// - reposition – if the entity centre has a customisable layout of insertion points ([IInsertionPointsWithCustomLayout#withCustomisableLayout()]), drag the title bar to move the EGI within or between the left, centre and right containers of insertion points.
///
/// The state of the EGI is saved to local storage together with the custom layout of insertion points, where the EGI is identified as `egiInsertionPoint`.
/// Adding [#asInsertionPoint(String)] or [#asInsertionPoint()] keeps the custom layout saved by users, where the EGI shown as an insertion point takes the place of the EGI without a title bar (identified as `egi`).
/// Removing that call resets the custom layout, as the EGI shown as an insertion point may have been moved to any container.
///
/// This is optional: without calling [#asInsertionPoint(String)] or [#asInsertionPoint()], the EGI is shown as is, without a title bar.
///
public interface IEgiInsertionPoint<T extends AbstractEntity<?>> extends IInsertionPointsAndAlternativeViews<T> {

    /// Shows the EGI as an insertion point, whose title bar displays the specified title.
    ///
    /// @param title the title to display; it must not be blank
    ///
    IEgiInsertionPointTitlebarStyle<T> asInsertionPoint(final String title);

    /// Shows the EGI as an insertion point, whose title bar displays the same title as the entity centre has.
    /// This is the title of the nearest menu item, dialog or insertion point that contains the centre:
    /// - for a centre in a section of a compound master, the title of the compound master's menu item for that section (e.g., "Tasks");
    /// - for a centre in a master opened in a dialog by an action, the title of that dialog, which is the short description of the action (a dynamic action without one takes it from the master it opens);
    /// - for a centre in a master loaded into an insertion point, the title of that insertion point, which is the short description of its action (e.g., "Work Queue: To Schedule");
    /// - otherwise, the title of the main menu item (e.g., "Work Board").
    ///
    /// Unlike the title of the page, the title bar shows only that title, without the name of the centre configuration (save-as name).
    /// If that title is empty (e.g., the action of the dialog or insertion point has no short description), the title bar is not shown.
    /// The EGI is then shown as is: its minimised, maximised and detached states, saved where it has a title bar, apply again only once the title bar is shown.
    ///
    IEgiInsertionPointTitlebarStyle<T> asInsertionPoint();

}
