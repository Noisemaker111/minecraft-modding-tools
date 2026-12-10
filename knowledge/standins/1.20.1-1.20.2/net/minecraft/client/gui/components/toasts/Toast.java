package mmt.standin.net.minecraft.client.gui.components.toasts;

import mmt.standin.net.minecraft.client.gui.LegacyGuiTexture;
import mmt.standin.net.minecraft.client.gui.LegacyGuiTexture.Sprite;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.20.1's Toast.TEXTURE on 1.20.2. The old client jar's toast classes draw four 160 x 32 rows of
 * textures/gui/toasts.png and TutorialToast.Icons draws 20 x 20 tiles starting at x = 176.
 * The 1.20.2 client jar's toast sprites match those rectangles pixel for pixel.
 * Fabric's 1.20.2 notes (https://fabricmc.net/2023/09/12/1202.html) say "Texture rendering methods have
 * changed; drawTexture calls should be replaced with drawGuiTexture." Old callers still pass sheet UVs.
 */
public final class Toast {
    private static final LegacyGuiTexture SHEET = new LegacyGuiTexture("toasts", 256,
            new Sprite("toast/advancement", 0, 0, 160, 32),
            new Sprite("toast/recipe", 0, 32, 160, 32),
            new Sprite("toast/system", 0, 64, 160, 32),
            new Sprite("toast/tutorial", 0, 96, 160, 32),
            new Sprite("toast/movement_keys", 176, 0, 20, 20),
            new Sprite("toast/mouse", 196, 0, 20, 20),
            new Sprite("toast/tree", 216, 0, 20, 20),
            new Sprite("toast/recipe_book", 176, 20, 20, 20),
            new Sprite("toast/wooden_planks", 196, 20, 20, 20),
            new Sprite("toast/social_interactions", 216, 20, 20, 20),
            new Sprite("toast/right_click", 236, 20, 20, 20));

    private Toast() {}

    public static ResourceLocation TEXTURE() {
        return SHEET.location();
    }
}
