package ua.com.fielden.platform.web.centre.api.insertion_points;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.api.alternative_view.IAlternativeView;

/// A contract to continue the configuration of an entity centre with insertion points ([IInsertionPoints]) and alternative views ([IAlternativeView]), or to complete it.
/// It follows the configuration of the result set, including the EGI shown as an insertion point, if specified (see [IEgiInsertionPoint]).
///
public interface IInsertionPointsAndAlternativeViews<T extends AbstractEntity<?>> extends IInsertionPoints<T>, IAlternativeView<T> {
}
