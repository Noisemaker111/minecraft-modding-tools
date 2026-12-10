package mmt.standin.net.minecraft.client.gui.screens.social;

import mmt.standin.net.minecraft.client.gui.LegacyGuiTexture;
import mmt.standin.net.minecraft.client.gui.LegacyGuiTexture.Sprite;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.20.1's PlayerEntry.REPORT_BUTTON_LOCATION on 1.20.2.
 *
 * In the 1.20.1 client jar, PlayerEntry's ImageButton draws 20 x 20 regions at y = 0, 20 and 40 of
 * textures/gui/report_button.png (64 x 64). The 1.20.2 client jar supplies those same pixels as separate sprites.
 * Fabric's 1.20.2 notes (https://fabricmc.net/2023/09/12/1202.html) describe the change: "since the game
 * no longer uses atlases in GUI textures, there is no need to specify UV." Old callers still pass sheet UVs.
 */
public final class PlayerEntry {
    private static final String REPORT = "social_interactions/report_button";
    private static final LegacyGuiTexture SHEET = new LegacyGuiTexture("report_button", 64,
            new Sprite(REPORT, 0, 0, 20, 20),
            new Sprite(REPORT + "_highlighted", 0, 20, 20, 20),
            new Sprite(REPORT + "_disabled", 0, 40, 20, 20));

    private PlayerEntry() {}

    public static ResourceLocation REPORT_BUTTON_LOCATION() {
        return SHEET.location();
    }
}
