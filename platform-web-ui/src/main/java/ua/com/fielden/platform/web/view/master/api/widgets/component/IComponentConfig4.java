package ua.com.fielden.platform.web.view.master.api.widgets.component;

import ua.com.fielden.platform.entity.AbstractEntity;

/// A contract for declaring attributes of a component element.
/// It is also for declaring whether the component is blocked while the master entity is unsaved.
///
public interface IComponentConfig4<T extends AbstractEntity<?>> extends IComponentConfig5<T> {

    /// Declares an attribute of the component element.
    ///
    /// The name is in dash-case, as it appears in HTML, such as `centre-uuid`.
    /// The value is either static, such as `compact`, or a pass-through binding expression over the master.
    /// Such an expression is, for example, `[[centreUuid]]`.
    /// Attributes are rendered in the order of their first declaration.
    /// Declaring an attribute again replaces its value.
    /// This lets a declaration override an attribute set elsewhere, such as in a shared configuration.
    ///
    IComponentConfig4<T> withAttr(final String name, final CharSequence value);

    /// Declares an attribute of the component element that is bound to the value of a property of the entity of the master.
    ///
    /// The property is given by a name, which may be dot-notated, such as `location.gisInfo`.
    /// It may also be given by a metamodel reference, such as `Location_.gisInfo()`.
    /// The value follows the entity that the component is bound to.
    /// It is passed to the component as is, such as an entity, a number or a collection of entities.
    /// The property must be fetched with the master entity.
    /// The attribute is ordered and replaced as one declared with [#withAttr(String, CharSequence)].
    ///
    IComponentConfig4<T> withPropAttr(final String name, final CharSequence propPath);

    /// Keeps the component interactive while the master entity is unsaved.
    ///
    /// By default, a component in a master for a persistent entity type is blocked.
    /// It is blocked while the entity is new or has changes that are not yet saved.
    /// A pane then covers the component with a message to save or cancel the changes.
    /// Neither the component nor its action can be interacted with.
    /// This declaration is intended for components that stay consistent with the entity while it is unsaved.
    /// Such components display values of the master entity itself, or data that depends on them.
    /// An example is an embedded centre restricted by a property of the entity.
    ///
    IComponentConfig5<T> skipBlockingWhenUnsaved();

}
