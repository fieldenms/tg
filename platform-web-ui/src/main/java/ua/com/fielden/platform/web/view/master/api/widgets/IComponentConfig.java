package ua.com.fielden.platform.web.view.master.api.widgets;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.view.master.api.widgets.component.IComponentConfig0;

/// A configuration for an application-provided web component in an entity master.
/// A component in place of an editor represents a property, and is declared with `asComponent`.
/// A component bound to the entity of the master rather than to any of its properties is declared with `addComponent`.
/// It is placed in the master layout next to the editors.
///
/// The component is read-only.
/// The component receives the fully-fledged entity of the master in `entity`, rather than the binding entity of editors.
/// A component in place of an editor also receives the name of its property in `property-name`.
/// Both forms are configured with the same declarations.
/// Their defaults differ where the form matters, as described for each declaration.
///
public interface IComponentConfig<T extends AbstractEntity<?>> extends IComponentConfig0<T> {

    /// Specifies the title of the component, which the component may display as its caption.
    /// By default, a component in place of an editor receives the title of its property.
    /// A component bound to the entity receives no title.
    ///
    IComponentConfig0<T> withTitle(final String title);

}
