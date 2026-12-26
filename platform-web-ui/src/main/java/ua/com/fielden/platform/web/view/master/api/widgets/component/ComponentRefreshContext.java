package ua.com.fielden.platform.web.view.master.api.widgets.component;

import ua.com.fielden.platform.entity.AbstractEntity;

import java.util.Set;

/// The context in which an [IComponentRefreshCondition] decides whether to refresh a component.
/// The condition decides that after a validation of the master entity.
///
/// The properties whose values the user changed are those changed since the previous validation.
/// The dirtiness of properties does not tell them.
/// Each validation applies all the changes that are not yet saved to the saved entity.
/// So, a property stays dirty from its first change until the entity is saved.
/// Also, every property of a new entity is dirty.
///
/// @param entity the entity produced by the validation.
///     It has the changes of the user applied, and the values that definers set in turn.
/// @param changedProps the names of the properties of the master entity whose values the user changed
/// @param <T> the entity type of the master
///
public record ComponentRefreshContext<T extends AbstractEntity<?>>(T entity, Set<String> changedProps) {

    public ComponentRefreshContext {
        changedProps = Set.copyOf(changedProps);
    }

    /// Determines whether the user changed the value of property `propName` of the master entity.
    /// The property is given by its name or by its metamodel reference, such as `Vehicle_.model()`.
    /// The changed properties are the top-level properties of the master entity, which its editors represent.
    /// So, a dot-notated property, such as `Vehicle_.model().make()`, is never changed.
    ///
    public boolean isChanged(final CharSequence propName) {
        return changedProps.contains(propName.toString());
    }

}
