package mmt.standin.net.minecraft.client.gui.screens.options;

import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;

/**
 * 26.2's constructor stored inWorld to show the World Options button. 26.3's OptionsScreen
 * no longer has that button and its constructor only needs the parent and settings.
 * The NeoForge 26.3 primer lists the removal of HasGamemasterPermissionReaction from OptionsScreen.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class OptionsScreen {

    private OptionsScreen() {}

    public static net.minecraft.client.gui.screens.options.OptionsScreen init(Screen parent, Options options, boolean inWorld) {
        return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, options);
    }
}
