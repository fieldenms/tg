package ua.com.fielden.platform.web.view.master.api.widgets.component.impl;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.utils.Pair;

import java.util.Map;

/// A widget that represents a property with an application-provided web component in place of a platform editor.
///
/// The component is read-only.
/// It receives the fully-fledged entity of the master in `entity`, rather than the binding entity of editors.
/// It receives the name of the property in `property-name`.
/// It also receives the title and description of the property, unless others are declared for it.
/// It also receives the index of the property action to show, and the context of the master.
/// It also receives its height and minimum height, if declared.
/// Any other data it needs is declared as attributes, with either static values or pass-through binding expressions.
/// Such an expression is, for example, `[[centreUuid]]`.
/// By default, the component is blocked while the entity is unsaved, as rendered by [AbstractComponentWidget].
///
/// The master asks for refreshes whenever it retrieves or saves the entity.
/// Besides these, the component is refreshed by default whenever the value of its property changes.
/// It is refreshed whether the user or a definer changed the value.
/// The client-side component contract determines such a change by comparing the values.
/// It does so as the `refresh-on-property-change` flag tells it.
/// A refresh condition declared with `refreshWhen` takes the place of this default, and the flag is not rendered then.
///
/// The element id is `component_4_<property>`, which keeps the component apart from editors.
/// Editors are addressed by the entity binder through `editor_4_<property>`.
///
public class ComponentWidget extends AbstractComponentWidget {

    /// Creates a widget for the component at `widgetPath`, for `propertyName` of `entityType`.
    /// `widgetPath` is resolved as `/resources/<widgetPath>.js`.
    ///
    public ComponentWidget(final String widgetPath, final Pair<String, String> titleDesc, final Class<? extends AbstractEntity<?>> entityType, final String propertyName) {
        super(widgetPath, titleDesc, entityType, propertyName);
    }

    /// The name of the property, which is also the key of the property action of an editor.
    ///
    @Override
    public String componentKey() {
        return propertyName();
    }

    @Override
    protected String elementId() {
        return "component_4_" + propertyName();
    }

    @Override
    protected Map<String, Object> createAttributes() {
        final Map<String, Object> attrs = super.createAttributes();
        attrs.put("property-name", propertyName());
        // A `false` boolean attribute is not rendered.
        attrs.put("refresh-on-property-change", refreshCondition().isEmpty());
        return attrs;
    }

}
