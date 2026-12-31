package ua.com.fielden.platform.web.view.master.api.widgets.dsltext.impl;

import ua.com.fielden.platform.dsl.IDslSupport;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.view.master.api.widgets.impl.AbstractWidget;

import java.util.Map;

import static ua.com.fielden.platform.dsl.IDslSupport.maxSupportedLength;
import static ua.com.fielden.platform.reflection.TitlesDescsGetter.getTitleAndDesc;

/// The widget of an editor for text in a domain-specific language, which is supported by an implementation of [IDslSupport].
///
public class DslTextWidget extends AbstractWidget {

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
