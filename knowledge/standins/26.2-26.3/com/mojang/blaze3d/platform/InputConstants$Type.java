package mmt.standin.com.mojang.blaze3d.platform;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * 26.2 keeps physical keyboard keys under SCANCODE. 26.3 uses SDL scancodes for all keyboard keys,
 * so KEYBOARD is the category to compare against when checking for a physical key.
 * The NeoForge 26.3 primer's LWJGL with SDL section shows key mappings taking an SDL scancode.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class InputConstants$Type {

    private InputConstants$Type() {}

    public static InputConstants.Type SCANCODE() {
        return InputConstants.Type.KEYBOARD;
    }
}
