package mmt.standin.net.fabricmc.fabric.api.client.rendering.v1;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

/**
 * Fabric API 1.21.11 dispatched this array-backed event at the tail of Gui.render. Fabric API 26.1
 * drops the event and exposes the corresponding hooks through HudElementRegistry. Both game versions
 * draw sleep overlays even with the HUD hidden. With it visible, the player list is the last layer
 * before subtitles, which are either extracted now or deferred until after the HUD.
 */
public interface HudRenderCallback {

    Event EVENT = createEvent();

    void onHudRender(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);

    private static Event createEvent() {
        Event event = EventFactory.createArrayBacked(HudRenderCallback.class, listeners -> {
            HudRenderCallback[] callbacks = (HudRenderCallback[]) listeners;
            return (HudRenderCallback) (graphics, deltaTracker) -> {
                for (HudRenderCallback callback : callbacks) {
                    callback.onHudRender(graphics, deltaTracker);
                }
            };
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.SLEEP,
                Identifier.fromNamespaceAndPath("mmt", "legacy_hud_hidden"), (graphics, deltaTracker) -> {
                    if (Minecraft.getInstance().options.hideGui) {
                        dispatch(event, graphics, deltaTracker);
                    }
                });
        HudElementRegistry.attachElementAfter(VanillaHudElements.PLAYER_LIST,
                Identifier.fromNamespaceAndPath("mmt", "legacy_hud_deferred_subtitles"), (graphics, deltaTracker) -> {
                    Screen screen = Minecraft.getInstance().screen;
                    if (screen == null || screen.isInGameUi()) {
                        dispatch(event, graphics, deltaTracker);
                    }
                });
        HudElementRegistry.attachElementAfter(VanillaHudElements.SUBTITLES,
                Identifier.fromNamespaceAndPath("mmt", "legacy_hud_immediate_subtitles"), (graphics, deltaTracker) -> {
                    Screen screen = Minecraft.getInstance().screen;
                    if (screen != null && !screen.isInGameUi() && !Minecraft.getInstance().options.hideGui) {
                        dispatch(event, graphics, deltaTracker);
                    }
                });
        return event;
    }

    private static void dispatch(Event event, GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        ((HudRenderCallback) event.invoker()).onHudRender(graphics, deltaTracker);
    }
}
