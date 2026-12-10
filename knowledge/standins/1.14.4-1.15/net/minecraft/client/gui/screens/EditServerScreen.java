package mmt.standin.net.minecraft.client.gui.screens;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * 1.14.4's EditServerScreen constructor on 1.15.
 *
 * Both game jars pass true on save and false on Cancel via the callback. In 1.15 the constructor also takes the
 * screen to restore on Escape, and JoinMultiplayerScreen passes itself. Capture the active screen for legacy callers.
 *
 * Fabric's 1.15 update notes (https://fabricmc.net/2019/12/10/115.html) do not mention this constructor.
 */
public final class EditServerScreen {

    private EditServerScreen() {}

    public static net.minecraft.client.gui.screens.EditServerScreen init(BooleanConsumer callback, ServerData server) {
        return new net.minecraft.client.gui.screens.EditServerScreen(Minecraft.getInstance().screen, callback, server);
    }
}
