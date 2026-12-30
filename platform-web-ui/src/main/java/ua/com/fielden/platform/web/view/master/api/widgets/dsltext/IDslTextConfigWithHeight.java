package ua.com.fielden.platform.web.view.master.api.widgets.dsltext;

import ua.com.fielden.platform.entity.AbstractEntity;

public interface IDslTextConfigWithHeight<T extends AbstractEntity<?>> extends IDslTextConfigWithMinHeight<T> {

    /// Sets the initial height of the editor, in pixels, which the user can change.
    /// Without it, the height follows the text.
    ///
    IDslTextConfigWithMinHeight<T> withHeight(int height);

}
