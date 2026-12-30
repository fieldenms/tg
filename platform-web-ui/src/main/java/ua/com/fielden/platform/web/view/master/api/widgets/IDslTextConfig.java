package ua.com.fielden.platform.web.view.master.api.widgets;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.view.master.api.widgets.dsltext.IDslTextConfigWithHeight;

/// Configuration of an editor for text in a domain-specific language.
///
public interface IDslTextConfig<T extends AbstractEntity<?>> extends IDslTextConfigWithHeight<T> {}
