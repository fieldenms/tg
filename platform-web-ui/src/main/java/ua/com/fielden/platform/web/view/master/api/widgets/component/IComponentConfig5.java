package ua.com.fielden.platform.web.view.master.api.widgets.component;

import ua.com.fielden.platform.entity.AbstractEntity;

/// A contract for declaring the condition for refreshing a component after a validation of the master entity.
///
public interface IComponentConfig5<T extends AbstractEntity<?>> extends IComponentConfig6<T> {

    /// Declares the condition for refreshing the component after a validation of the master entity.
    ///
    /// The master refreshes the component whenever it retrieves the entity, and whenever it saves the entity.
    /// It retrieves the entity when the master is opened and when its changes are cancelled.
    /// Between these, a component in place of an editor is refreshed by default whenever the value of its property changes.
    /// It is refreshed whether the user or a definer changed the value, and not when other properties change.
    /// By default, a component bound to the entity is not refreshed between these.
    /// With a condition, the component is refreshed instead after each validation of a change made by the user.
    /// The condition must hold for the validation, as described in [IComponentRefreshCondition].
    /// A refresh asked for while the component is blocked takes place once it is unblocked.
    /// A save or a cancel unblocks it.
    /// So, a condition takes effect for components declared with `skipBlockingWhenUnsaved`.
    /// It also takes effect in masters of entity types that are not persistent.
    ///
    IComponentConfig6<T> refreshWhen(final Class<? extends IComponentRefreshCondition<T>> condition);

}
