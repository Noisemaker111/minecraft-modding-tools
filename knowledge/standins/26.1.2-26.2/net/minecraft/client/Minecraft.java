package mmt.standin.net.minecraft.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.resources.SplashManager;
import net.minecraft.client.resources.WaypointStyleManager;

/**
 * 26.1.2's Minecraft on 26.2.
 *
 * Read from both releases: 26.1.2's Minecraft.getMainRenderTarget() returned the main render target; 26.2 keeps it on the
 * GameRenderer (minecraft.gameRenderer.mainRenderTarget()), the target the game itself draws to. 26.1.2's
 * isSingleplayer() was a single-player server that is not opened to the network (getSingleplayerServer() != null and not
 * isPublished()); 26.2 drops it and asks the same where it pauses the game. So each old method reads the same thing where
 * 26.2 keeps it. 26.1.2's renderBuffers() returned the RenderBuffers the Minecraft object made and handed to its game
 * and level renderers (the buffer source mods draw into, the outline and crumbling buffers); 26.2 makes them in the
 * GameRenderer instead, which keeps them and gives them out with GameRenderer.renderBuffers().
 *
 * In 26.1.2 Minecraft owned the active screen and overlay, their transitions, and the UI managers. In 26.2 the same
 * screen transition (including removal and initialization) is Gui.setScreen, the same guarded chat opening is
 * Gui.openChatScreen, and the UI state is exposed by Gui and its Hud. Direct writes of the old public screen field
 * use the port's access widening on Gui.screen, preserving an assignment without running the screen lifecycle.
 *
 * Agrees with NeoForge's 26.1.2 -> 26.2 primer (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md, CC BY 4.0): "getMainRenderTarget -> GameRenderer#mainRenderTarget", and whose list of removals names "Minecraft: isSingleplayer"; "GameRenderer no longer takes in the RenderBuffers", "renderBuffers - The render buffers used for sections, outlines, and crumbling overlays", and its example "Minecraft.getInstance().gameRenderer.renderBuffers().bufferSource()".
 * The same primer lists "screen -> Gui#screen", "setScreen -> Gui#setScreen", and "getWaypointStyles -> Hud#getWaypointStyles".
 */
public final class Minecraft {

    private Minecraft() {}

    public static RenderTarget getMainRenderTarget(net.minecraft.client.Minecraft self) {
        return self.gameRenderer.mainRenderTarget();
    }

    public static RenderBuffers renderBuffers(net.minecraft.client.Minecraft self) {
        return self.gameRenderer.renderBuffers();
    }

    public static boolean isSingleplayer(net.minecraft.client.Minecraft self) {
        return self.getSingleplayerServer() != null && !self.getSingleplayerServer().isPublished();
    }

    public static Screen screen(net.minecraft.client.Minecraft self) {
        return self.gui.screen();
    }

    public static void screen(net.minecraft.client.Minecraft self, Screen screen) {
        self.gui.screen = screen;
    }

    public static void setScreen(net.minecraft.client.Minecraft self, Screen screen) {
        self.gui.setScreen(screen);
    }

    public static Overlay getOverlay(net.minecraft.client.Minecraft self) {
        return self.gui.overlay();
    }

    public static void setOverlay(net.minecraft.client.Minecraft self, Overlay overlay) {
        self.gui.setOverlay(overlay);
    }

    public static void openChatScreen(net.minecraft.client.Minecraft self, ChatComponent.ChatMethod method) {
        self.gui.openChatScreen(method);
    }

    public static ToastManager getToastManager(net.minecraft.client.Minecraft self) {
        return self.gui.toastManager();
    }

    public static ToastManager toastManager(net.minecraft.client.Minecraft self) {
        return self.gui.toastManager();
    }

    public static SplashManager getSplashManager(net.minecraft.client.Minecraft self) {
        return self.gui.splashManager();
    }

    public static ChatListener getChatListener(net.minecraft.client.Minecraft self) {
        return self.gui.chatListener();
    }

    public static WaypointStyleManager getWaypointStyles(net.minecraft.client.Minecraft self) {
        return self.gui.hud.getWaypointStyles();
    }
}
