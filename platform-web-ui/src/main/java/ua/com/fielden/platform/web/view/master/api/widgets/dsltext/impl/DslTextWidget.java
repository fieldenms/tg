package ua.com.fielden.platform.web.view.master.api.widgets.dsltext.impl;

import ua.com.fielden.platform.dsl.IDslSupport;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.web.view.master.api.widgets.impl.AbstractWidget;

import java.util.Map;

import static ua.com.fielden.platform.entity.annotation.IsProperty.DEFAULT_LENGTH;
import static ua.com.fielden.platform.entity.annotation.IsProperty.MAX_LENGTH;
import static ua.com.fielden.platform.reflection.AnnotationReflector.getPropertyAnnotationOptionally;
import static ua.com.fielden.platform.reflection.TitlesDescsGetter.getTitleAndDesc;

/// The widget of an editor for text in a domain-specific language, which is supported by an implementation of [IDslSupport].
///
public class DslTextWidget extends AbstractWidget {

    /// The limit for properties that do not limit the length of their values.
    ///
    public static final int DEFAULT_SUPPORTED_LENGTH = 20_000;

    private final Class<? extends AbstractEntity<?>> entityType;
    private final Class<? extends IDslSupport<?>> supportType;

    private int height = 0; // follows the text
    private int minHeight = 25;

    public DslTextWidget(
            final Class<? extends AbstractEntity<?>> entityType,
            final String propertyName,
            final Class<? extends IDslSupport<?>> supportType)
    {
        super("editors/tg-dsl-text-editor", getTitleAndDesc(propertyName, entityType), propertyName);
        this.entityType = entityType;
        this.supportType = supportType;
    }

    /// Returns the length of the longest text that is passed to the language support of a property.
    /// It is the length declared for the property, or [#DEFAULT_SUPPORTED_LENGTH] if there is no limit.
    ///
    /// The editor does not request support for a longer text, and the server refuses such requests.
    ///
    public static int maxSupportedLength(final Class<? extends AbstractEntity<?>> entityType, final CharSequence propertyName) {
        return getPropertyAnnotationOptionally(IsProperty.class, entityType, propertyName.toString())
               .map(IsProperty::length)
               .filter(length -> length > DEFAULT_LENGTH && length < MAX_LENGTH)
               .orElse(DEFAULT_SUPPORTED_LENGTH);
    }

    public Class<? extends IDslSupport<?>> supportType() {
        return supportType;
    }

    public void setHeight(final int height) {
        this.height = height;
    }

    public void setMinHeight(final int minHeight) {
        this.minHeight = minHeight;
    }

    @Override
    protected Map<String, Object> createCustomAttributes() {
        final Map<String, Object> attrs = super.createCustomAttributes();
        attrs.put("entity-type", entityType.getName());
        attrs.put("max-supported-length", maxSupportedLength(entityType, propertyName()));
        attrs.put("create-modified-properties-holder", "[[_createModifiedPropertiesHolder]]");
        attrs.put("originally-produced-entity", "[[_originallyProducedEntity]]");
        if (height > 0) {
            attrs.put("height", height + "px");
        }
        if (minHeight > 0) {
            attrs.put("min-height", minHeight + "px");
        }
        return attrs;
    }

}
