package ua.com.fielden.platform.web.view.master.api.widgets.dsltext;

import ua.com.fielden.platform.entity.AbstractEntity;

public interface IDslTextConfigWithMinHeight<T extends AbstractEntity<?>> extends IDslTextConfig1<T> {

    /// Sets the height, in pixels, below which the user cannot reduce the editor.
    ///
    IDslTextConfig1<T> withMinHeight(int minHeight);

}
