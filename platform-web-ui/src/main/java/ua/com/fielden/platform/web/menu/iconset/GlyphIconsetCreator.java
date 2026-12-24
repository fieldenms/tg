package ua.com.fielden.platform.web.menu.iconset;

import java.io.IOException;

import ua.com.fielden.platform.svg.combining.IronIconsetUtility;

/// The creator of icon set `tg-glyphs` with glyphs for modules of the main menu, see `IModuleConfig2.glyph(String)`.
///
/// Glyphs are drawn in a single colour, which is the current colour of the element that shows them.
/// They are named after what they show, and their size is 48 by 48.
///
public class GlyphIconsetCreator {

    public static void main(final String[] args) throws IOException {
        final String srcFolder = "src/main/resources/images/glyphs";
        final String iconsetId = "tg-glyphs";
        final int svgWidth = 48;
        final String outputFile = "src/main/resources/images/tg-glyphs.js";
        final IronIconsetUtility iconsetUtility = new IronIconsetUtility(iconsetId, svgWidth, srcFolder);
        iconsetUtility.createSvgIconset(outputFile);
    }

}
