package ua.com.fielden.platform.web.resources.webui.test_entities;

import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;

/// The menu item type of a centre whose summaries are marked for Home.
///
@EntityType(TgVehicle.class)
public class MiTgVehicle extends MiWithConfigurationSupport<TgVehicle> {}
