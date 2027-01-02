package ua.com.fielden.platform.web.view.master.api.helpers;

import java.util.Optional;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.web.interfaces.ILayout.Device;
import ua.com.fielden.platform.web.interfaces.ILayout.Orientation;
import ua.com.fielden.platform.web.layout.grid.IGridLayoutConfiguration;

public interface IActionBarLayoutConfig0<T extends AbstractEntity<?>> {

    /// Sets a flex action bar layout for the given `device` and `orientation` from its layout string.
    ///
    IActionBarLayoutConfig1<T> setActionBarLayoutFor(final Device device, final Optional<Orientation> orientation, final String flexString);

    /// Sets a grid action bar layout for the given `device` and `orientation`.
    ///
    IGridActionBarLayoutConfig1<T> setActionBarLayoutFor(final Device device, final Optional<Orientation> orientation, final IGridLayoutConfiguration grid);
}