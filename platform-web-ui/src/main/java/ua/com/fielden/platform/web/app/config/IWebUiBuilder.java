package ua.com.fielden.platform.web.app.config;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.app.exceptions.WebUiBuilderException;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.centre.api.actions.EntityActionConfig;
import ua.com.fielden.platform.web.custom_view.AbstractCustomView;
import ua.com.fielden.platform.web.view.master.EntityMaster;

import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/// A contract for building a Web UI configuration.
///
public interface IWebUiBuilder {

    /// Specifies the main environmental top panel style and its watermark.
    ///
    /// @param backgroundColour a background HTML colour for the top panel, e.g. #44750C.
    /// @param watermark        a text to be as a custom label in the middle of the top panel.
    /// @param cssWatermark     CSS to style the watermark text (e.g. `font-weight:bold;opacity:0.5`).
    ///
    IWebUiBuilder withTopPanelStyle(final Optional<String> backgroundColour, final Optional<String> watermark, final Optional<String> cssWatermark);

    /// Specifies the background of Home, the starting page of the new navigation.
    ///
    /// The image is shown behind the greeting, at the top right corner of the page, where it fades out towards the left and the bottom.
    /// It covers its area and is centred there, so its edges may be cut off, which `cssImage` can adjust.
    ///
    /// Applications need to be vulcanised after a change of the image, which provides it with a checksum.
    /// In deployment mode, clients can load only resources that have one.
    ///
    /// @param image    a path of the image among web resources, which starts with `/resources/`, e.g. `/resources/images/home.svg`.
    /// @param colour   an HTML colour for the whole page, e.g. `#366A8D`.
    ///                 Text on it is white, so the colour should be dark enough.
    ///                 If empty, the page is light grey and its text is dark.
    /// @param cssImage CSS to adjust the area of the image and the position of the image in it.
    ///                 E.g., `top:16px;background-position:top` starts the image 16 pixels below the top of the page, without cutting its upper edge off.
    /// @throws WebUiBuilderException if `image` is not a path of a web resource.
    ///
    IWebUiBuilder withHomeBackground(final Optional<String> image, final Optional<String> colour, final Optional<String> cssImage);

    /// Includes entities of the specified types into recent records, which are the persisted entities that a user has opened last.
    /// Only entities of included types are recorded, and *Recent* has no records if an application includes no types.
    ///
    /// Recent records are meant for returning to one's work, and there are only a few places for them.
    /// So, include types whose entities are of interest by themselves, such as work orders, rather than table codes or the details of one-to-many associations.
    ///
    /// The types need to be persistent and have masters, either simple or compound.
    /// An inclusion applies only to the specified types, and not to their subtypes.
    /// Clients receive the types with the application configuration, and so upon loading the application.
    ///
    /// This method can be called several times, e.g., next to the registration of masters.
    ///
    /// @throws WebUiBuilderException if any of the types is not persistent
    ///
    IWebUiBuilder includeIntoRecentRecords(final Set<Class<? extends AbstractEntity<?>>> entityTypes);

    /// Sets the minimal desktop width.
    ///
    IWebUiBuilder setMinDesktopWidth(int width);

    /// Sets the minimal tablet width
    ///
    IWebUiBuilder setMinTabletWidth(int width);

    /// Sets the locale.
    ///
    IWebUiBuilder setLocale(String locale);

    /// Sets the date format.
    ///
    IWebUiBuilder setDateFormat(String dateFormat);

    /// Sets the time format.
    ///
    IWebUiBuilder setTimeFormat(String timeFormat);

    /// Sets the time with millis format.
    ///
    IWebUiBuilder setTimeWithMillisFormat(String timeWithMillisFormat);

    /// Registers `master` with this configuration.
    ///
    /// @throws WebUiBuilderException If a master for the entity type associated with `master` has already been registered.
    ///
    /// @return This builder.
    ///
    <T extends AbstractEntity<?>> IWebUiBuilder addMaster(final EntityMaster<T> master);

    /// Registers `master` with this configuration.
    ///
    /// @throws WebUiBuilderException If a master for the entity type associated with `master` has already been registered.
    ///
    /// @return The `master` object.
    ///
    <ENTITY_TYPE extends AbstractEntity<?>> EntityMaster<ENTITY_TYPE> register(final EntityMaster<ENTITY_TYPE> master);

    /// Returns an optional describing a master for the specified entity type.
    /// The value is present iff the master is registered.
    ///
    <T extends AbstractEntity<?>> Optional<EntityMaster<T>> getMaster(final Class<T> entityType);

    /// Registers `centre` with this configuration.
    ///
    /// @throws WebUiBuilderException If a centre for the entity type associated with `centre` has already been registered.
    ///
    /// @return The `centre` object.
    ///
    <ENTITY_TYPE extends AbstractEntity<?>> EntityCentre<ENTITY_TYPE> register(final EntityCentre<ENTITY_TYPE> centre);

    /// Registers `centre` with this configuration.
    ///
    /// @throws WebUiBuilderException If a centre for the entity type associated with `centre` has already been registered.
    ///
    /// @return This builder.
    ///
    <M extends MiWithConfigurationSupport<?>> IWebUiBuilder addCentre(final EntityCentre<?> centre);

    /// Returns an optional describing a centre for the specified entity type.
    /// The value is present iff the centre is registered.
    ///
    <M extends MiWithConfigurationSupport<?>> Optional<EntityCentre<?>> getCentre(final Class<M> menuType);

    /// Registers a custom view with this configuration.
    ///
    IWebUiBuilder addCustomView(final AbstractCustomView customView);

    /// Builds the configuration.
    ///
    IWebUiConfig done();

    /// Registers (associates and caches) entity action configuration `openMasterActionConfig` for `entityType`.
    /// `openMasterActionConfig` must represent an action to open an Entity Master for `entityType`.
    ///
    /// @throws WebUiBuilderException If an action configuration is registered with the same entity type more than once.
    ///
    <T extends AbstractEntity<?>> IWebUiBuilder registerOpenMasterAction(final Class<T> entityType, final EntityActionConfig openMasterActionConfig);

    /// Returns a supplier to lazily obtain an "open entity master" action configuration for `entityType`.
    /// The returned supplier is never `null`, but its result is optional and could be empty.
    ///
    <T extends AbstractEntity<?>> Supplier<Optional<EntityActionConfig>> getOpenMasterAction(final Class<T> entityType);

    /// Register `actionConfig` as an "extra" action that is not exposed in the UI, but exists for other server-side purposes.
    ///
    IWebUiBuilder registerExtraAction(EntityActionConfig actionConfig);

}
