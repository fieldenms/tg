package ua.com.fielden.platform.web.view.master.api.widgets.component.impl;

import ua.com.fielden.platform.entity.AbstractEntity;

import static ua.com.fielden.platform.utils.Pair.pair;

/// A widget that represents an application-provided web component bound to the entity of a master.
/// The component is bound to the entity rather than to any of its properties.
/// The component is placed in the master layout next to the editors.
///
/// The component is read-only.
/// It receives the fully-fledged entity of the master in `entity`, rather than the binding entity of editors.
/// It also receives the title and description declared for it, if any.
/// It also receives the index of the action to show, and the context of the master.
/// It also receives its height and minimum height, if declared.
/// Any other data it needs is declared as attributes, with either static values or pass-through binding expressions.
/// Such an expression is, for example, `[[centreUuid]]`.
/// By default, the component is blocked while the entity is unsaved, as rendered by [AbstractComponentWidget].
///
/// The component is identified in the master by [#componentKey()].
/// The key is the element id, and the key of its action index and of its refresh condition.
///
/// The widget has no property name, so its actions have no chosen property.
/// Its action is declared as for property widgets.
/// It is a single action, or a multi-action whose selector chooses the action to show for the entity.
///
public class EntityComponentWidget extends AbstractComponentWidget {

    private final String componentKey;

    /// Creates a widget for the component at `importPath`, in a master for `entityType`.
    /// `importPath` is resolved as `/resources/<importPath>.js`.
    ///
    public EntityComponentWidget(final String importPath, final Class<? extends AbstractEntity<?>> entityType, final String componentKey) {
        super(importPath, pair(null, null), entityType, null);
        this.componentKey = componentKey;
    }

    /// The key that identifies the component in the master.
    /// It distinguishes the components of a master from one another, from its editors and from its properties.
    /// It is the id of the component element.
    /// The index of the action to show is calculated for the entity under this key.
    /// It is calculated among the property action indices of the master.
    /// The master also collects the refresh condition of the component under this key.
    ///
    @Override
    public String componentKey() {
        return componentKey;
    }

}
