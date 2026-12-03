package ua.com.fielden.platform.web.centre.api.resultset;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.api.resultset.layout.ICollapsedCardLayoutConfig;

/// A contract to show the EGI of an entity centre as an insertion point, which has a title bar.
/// It is available right after all properties of the EGI are specified.
///
/// This is optional: without calling either of the `asInsertionPoint` methods, the EGI is shown as is, without a title bar.
///
public interface IResultSetBuilder5aEgiInsertionPoint<T extends AbstractEntity<?>> extends ICollapsedCardLayoutConfig<T> {

    /// Shows the EGI as an insertion point, whose title bar displays the specified title.
    ///
    /// @param title the title to display; it must not be blank
    ///
    IResultSetBuilder5bTitlebarStyle<T> asInsertionPoint(final String title);

    /// Shows the EGI as an insertion point, whose title bar displays the same title as the entity centre has.
    /// This is the title of the nearest menu item, dialog or insertion point that contains the centre:
    /// - for a centre in a section of a compound master, the title of the compound master's menu item for that section (e.g., "Tasks");
    /// - for a centre in a master opened in a dialog by an action, the title of that dialog, which is the short description of the action (a dynamic action without one takes it from the master it opens);
    /// - for a centre in a master loaded into an insertion point, the title of that insertion point, which is the short description of its action (e.g., "Work Queue: To Schedule");
    /// - otherwise, the title of the main menu item (e.g., "Work Board").
    ///
    /// Unlike the title of the page, the title bar shows only that title, without the name of the centre configuration (save-as name).
    ///
    IResultSetBuilder5bTitlebarStyle<T> asInsertionPoint();

}
