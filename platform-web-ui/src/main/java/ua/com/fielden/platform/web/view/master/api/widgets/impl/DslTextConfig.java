package ua.com.fielden.platform.web.view.master.api.widgets.impl;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.view.master.api.helpers.IPropertySelector;
import ua.com.fielden.platform.web.view.master.api.widgets.IDslTextConfig;
import ua.com.fielden.platform.web.view.master.api.widgets.dsltext.IDslTextConfig0;
import ua.com.fielden.platform.web.view.master.api.widgets.dsltext.IDslTextConfig1;
import ua.com.fielden.platform.web.view.master.api.widgets.dsltext.IDslTextConfigWithMinHeight;
import ua.com.fielden.platform.web.view.master.api.widgets.dsltext.impl.DslTextWidget;

/// Implementation of [IDslTextConfig].
///
public class DslTextConfig<T extends AbstractEntity<?>>
        extends AbstractEditorWidgetConfig<T, DslTextWidget, IDslTextConfig0<T>>
        implements IDslTextConfig<T>
{

    public DslTextConfig(final DslTextWidget widget, final IPropertySelector<T> propSelector) {
        super(widget, propSelector);
    }

    @Override
    public IDslTextConfig0<T> skipValidation() {
        skipVal();
        return this;
    }

    @Override
    public IDslTextConfigWithMinHeight<T> withHeight(final int height) {
        widget().setHeight(height);
        return this;
    }

    @Override
    public IDslTextConfig1<T> withMinHeight(final int minHeight) {
        widget().setMinHeight(minHeight);
        return this;
    }

}
