package ua.com.fielden.platform.web.view.master.api;

import ua.com.fielden.platform.basic.IValueMatcherWithContext;
import ua.com.fielden.platform.dsl.IDslSupport;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.centre.api.actions.EntityActionConfig;
import ua.com.fielden.platform.web.centre.api.actions.multi.IEntityMultiActionSelector;
import ua.com.fielden.platform.web.centre.api.resultset.impl.FunctionalActionKind;
import ua.com.fielden.platform.web.interfaces.IRenderable;
import ua.com.fielden.platform.web.view.master.api.widgets.component.IComponentRefreshCondition;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.determinePropertyType;
import static ua.com.fielden.platform.utils.CollectionUtil.setOf;

/// An contract for entity master UI. It should be implemented by classes that represent a specific entity master.
///
public interface IMaster<T extends AbstractEntity<?>> {


    /// Entity masters may or may not provide information about specific entity value matchers.
    ///
    Optional<Class<? extends IValueMatcherWithContext<T, ?>>> matcherTypeFor(final String propName);

    /// Should be implemented by concrete entity master, returning an instance of IRenderable that is capable of rendering a completer master view.
    ///
    IRenderable render();


    /// Returns action configuration for concrete action kind and its number in that kind's space.
    ///
    EntityActionConfig actionConfig(final FunctionalActionKind actionKind, final int actionNumber);

    /// Creates a stream of all action configurations that are present in this master and associated with some [FunctionalActionKind].
    ///
    default Stream<EntityActionConfig> streamActionConfigs() {
        return Stream.of();
    }

    /// Returns `additionalProperties` for autocompleter configuration for property `propertyName`.
    /// Returns empty set if property is not entity-typed or if the property was not added to master configuration.
    ///
    default Set<String> additionalAutocompleterPropertiesFor(final String propertyName) {
        return setOf(); // empty by default
    }

    /// Returns the type of language support for property `propName`, if this master has a DSL text editor for it.
    ///
    default Optional<Class<? extends IDslSupport<? super T>>> dslSupportTypeFor(final String propName) {
        return Optional.empty();
    }

    /// Returns the map between property names and action selector for properties those have associated action.
    ///
    default Map<String, Class<? extends IEntityMultiActionSelector>> propertyActionSelectors() {
        return new HashMap<>();
    }

    /// Returns the declared conditions for refreshing components after a validation of the entity.
    /// They are keyed in the same way as [#propertyActionSelectors()].
    /// A component in place of an editor is keyed by its property name.
    /// A component bound to the entity is keyed by its component key.
    /// Components without a declared condition are not included.
    ///
    default Map<String, Class<? extends IComponentRefreshCondition<T>>> componentRefreshConditions() {
        return new HashMap<>();
    }

    /// Returns the optional entity type of the autocompleter associated with the specified property name.
    /// If the autocompleter is not of an entity type, an empty optional is returned.
    ///
    default <V extends AbstractEntity<?>> Optional<Class<V>> getAutocompleterAssociatedType(final Class<T> entityType, final String propertyName) {
        final var propertyType = determinePropertyType(entityType, propertyName);
        if (AbstractEntity.class.isAssignableFrom(propertyType)) {
            return Optional.of((Class<V>) propertyType);
        }
        return Optional.empty();
    }
}
