package ua.com.fielden.platform.web.menu.module;

/// A contract for declaring the glyph of a module of the main menu, which is optional.
///
public interface IModuleConfig2 extends IModuleConfigWithBgColor {

    /// Declares the glyph of this module, which is a single-colour icon that represents the module where its illustration would be too detailed, such as on the module strip.
    /// It is shown in white on a rounded tile in the caption colour of the module.
    ///
    /// The glyph is the name of an icon in icon set `tg-glyphs`, which is provided by the platform, e.g. `tg-glyphs:wrench`, or in an icon set of the application.
    /// An icon suits as a glyph if it is drawn in the current colour (`currentColor`, or without any `fill`).
    ///
    /// A module without a glyph is represented by its illustration, see [IModuleConfig0#icon(String)].
    /// So is a module whose glyph is not in any icon set that the application loads, which is reported with a warning in the browser console.
    ///
    IModuleConfigWithBgColor glyph(final String glyph);

}
