package mmt.standin.net.minecraft.client.gui.components;

import mmt.standin.net.minecraft.client.gui.LegacyGuiTexture;
import mmt.standin.net.minecraft.client.gui.LegacyGuiTexture.Sprite;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.20.1's AbstractWidget.WIDGETS_LOCATION on 1.20.2. The old client jar's widgets.png supplies the
 * button rows at y = 46, 66 and 86, the lock icons at y = 146, 166 and 186, and the HUD hotbar and
 * draft mark. TitleScreen uses the language tiles at y = 106 and 126. The 1.20.2 client jar supplies
 * these through AbstractButton, LockIconButton, Gui, PlayerEntry and TitleScreen as individual sprites.
 * TitleScreen layers the language sprite over its button; the button sprite metadata has a 3 px border.
 * Fabric's 1.20.2 notes (https://fabricmc.net/2023/09/12/1202.html) describe the removal of GUI atlases.
 * The sheet restores the drawn regions at their old UVs and leaves the retired decorations transparent.
 */
public final class AbstractWidget {
    private static final LegacyGuiTexture SHEET = new LegacyGuiTexture("widgets", 256,
            new Sprite("hud/hotbar", 0, 0, 182, 22),
            new Sprite("hud/hotbar_selection", 0, 22, 24, 23),
            new Sprite("hud/hotbar_offhand_left", 24, 22, 29, 24),
            new Sprite("hud/hotbar_offhand_right", 53, 22, 29, 24),
            new Sprite("hud/crosshair", 240, 0, 15, 15),
            new Sprite("icon/draft_report", 182, 24, 15, 15),
            new Sprite("widget/button_disabled", 0, 46, 200, 20),
            new Sprite("widget/button", 0, 66, 200, 20),
            new Sprite("widget/button_highlighted", 0, 86, 200, 20),
            Sprite.sliced("widget/button", 0, 106, 20, 20, 200, 3),
            Sprite.sliced("widget/button_highlighted", 0, 126, 20, 20, 200, 3),
            Sprite.overlay("icon/language", 3, 109, 15, 15),
            Sprite.overlay("icon/language", 3, 129, 15, 15),
            new Sprite("widget/locked_button", 0, 146, 20, 20),
            new Sprite("widget/unlocked_button", 20, 146, 20, 20),
            new Sprite("widget/locked_button_highlighted", 0, 166, 20, 20),
            new Sprite("widget/unlocked_button_highlighted", 20, 166, 20, 20),
            new Sprite("widget/locked_button_disabled", 0, 186, 20, 20),
            new Sprite("widget/unlocked_button_disabled", 20, 186, 20, 20));

    private AbstractWidget() {}

    public static ResourceLocation WIDGETS_LOCATION() {
        return SHEET.location();
    }
}
