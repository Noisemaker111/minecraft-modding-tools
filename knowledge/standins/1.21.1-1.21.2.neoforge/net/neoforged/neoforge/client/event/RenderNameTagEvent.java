package mmt.standin.net.neoforged.neoforge.client.event;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.util.TriState;

/**
 * 1.21.1's RenderNameTagEvent accessors on NeoForge 21.2 (1.21.2).
 *
 * Read from both releases: NeoForge 21.1 had a single RenderNameTagEvent carrying entity, content, poseStack,
 * multiBufferSource, packedLight, and TriState canRender. NeoForge 21.2 split it into abstract RenderNameTagEvent
 * with two subclasses: CanRender (carrying entity, content, originalContent, canRender) and DoRender (carrying
 * content, poseStack, multiBufferSource, packedLight). Forwarding to the concrete subclass preserves full semantics
 * for listeners subscribed to the base event type.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): RenderNameTagEvent was split into CanRender and DoRender.
 */
public final class RenderNameTagEvent {

    private RenderNameTagEvent() {}

    public static Component getContent(net.neoforged.neoforge.client.event.RenderNameTagEvent self) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.DoRender doRender) {
            return doRender.getContent();
        }
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.CanRender canRender) {
            return canRender.getContent();
        }
        return Component.empty();
    }

    public static void setContent(net.neoforged.neoforge.client.event.RenderNameTagEvent self, Component content) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.CanRender canRender) {
            canRender.setContent(content);
        }
    }

    public static Component getOriginalContent(net.neoforged.neoforge.client.event.RenderNameTagEvent self) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.CanRender canRender) {
            return canRender.getOriginalContent();
        }
        return getContent(self);
    }

    public static PoseStack getPoseStack(net.neoforged.neoforge.client.event.RenderNameTagEvent self) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.DoRender doRender) {
            return doRender.getPoseStack();
        }
        return new PoseStack();
    }

    public static MultiBufferSource getMultiBufferSource(net.neoforged.neoforge.client.event.RenderNameTagEvent self) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.DoRender doRender) {
            return doRender.getMultiBufferSource();
        }
        return Minecraft.getInstance().renderBuffers().bufferSource();
    }

    public static int getPackedLight(net.neoforged.neoforge.client.event.RenderNameTagEvent self) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.DoRender doRender) {
            return doRender.getPackedLight();
        }
        return LightTexture.FULL_BRIGHT;
    }

    public static Entity getEntity(net.neoforged.neoforge.client.event.RenderNameTagEvent self) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.CanRender canRender) {
            return canRender.getEntity();
        }
        return null;
    }

    public static TriState canRender(net.neoforged.neoforge.client.event.RenderNameTagEvent self) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.CanRender canRender) {
            return canRender.canRender();
        }
        return TriState.DEFAULT;
    }

    public static void setCanRender(net.neoforged.neoforge.client.event.RenderNameTagEvent self, TriState canRender) {
        if (self instanceof net.neoforged.neoforge.client.event.RenderNameTagEvent.CanRender event) {
            event.setCanRender(canRender);
        }
    }
}
