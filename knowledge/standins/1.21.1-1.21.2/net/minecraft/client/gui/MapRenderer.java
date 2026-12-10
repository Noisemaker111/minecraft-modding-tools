package mmt.standin.net.minecraft.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * 1.21.1's MapRenderer.render on 1.21.2.
 *
 * Read in both games: the old renderer got the map texture and drew the decorations in one call.
 * In 1.21.2 MapRenderer moved from client.gui to client.renderer. It extracts the texture and decorations
 * into MapRenderState, then renders that state with the same frame flag and light.
 * The NeoForge 1.21.2 primer describes the split into state extraction and drawing in its rendering section.
 */
public final class MapRenderer {

    private MapRenderer() {}

    public static void render(net.minecraft.client.renderer.MapRenderer self, PoseStack pose, MultiBufferSource buffers,
            MapId id, MapItemSavedData data, boolean inFrame, int light) {
        MapRenderState state = new MapRenderState();
        self.extractRenderState(id, data, state);
        self.render(state, pose, buffers, inFrame, light);
    }
}
