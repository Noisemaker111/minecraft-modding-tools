package mmt.standin.net.neoforged.neoforge.client.event;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * 1.21.1's RenderPlayerEvent.getEntity() and getRenderer() on NeoForge 21.2 (1.21.2).
 *
 * Read from both releases: NeoForge 21.1's RenderPlayerEvent extended PlayerEvent, so getEntity() returned the player
 * being drawn, and getRenderer() returned the PlayerRenderer. NeoForge 21.2's RenderPlayerEvent extends
 * RenderLivingEvent<AbstractClientPlayer, PlayerRenderState, PlayerModel> and carries the render state, not the player;
 * its getRenderer() is RenderLivingEvent's, typed LivingEntityRenderer. 1.21.2's PlayerRenderer.extractRenderState writes
 * the player's entity id into PlayerRenderState.id, and the player is that entity of the client level the renderer
 * draws from. The renderer the event carries is the PlayerRenderer that posted it.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): render events take an EntityRenderState in place of the entity.
 */
public final class RenderPlayerEvent {

    private RenderPlayerEvent() {}

    public static Player getEntity(net.neoforged.neoforge.client.event.RenderPlayerEvent self) {
        ClientLevel level = Minecraft.getInstance().level;
        PlayerRenderState state = (PlayerRenderState) self.getRenderState();
        Entity entity = level == null ? null : level.getEntity(state.id);
        return entity instanceof Player player ? player : null;
    }

    public static PlayerRenderer getRenderer(net.neoforged.neoforge.client.event.RenderPlayerEvent self) {
        return (PlayerRenderer) self.getRenderer();
    }
}
