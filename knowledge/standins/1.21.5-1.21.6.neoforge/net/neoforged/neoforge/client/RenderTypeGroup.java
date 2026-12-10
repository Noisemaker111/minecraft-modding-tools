package mmt.standin.net.neoforged.neoforge.client;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;

/**
 * RenderTypeGroup.block() in NeoForge 21.5.101 returned a block RenderType or null for EMPTY.
 * NeoForge 21.6.20-beta stores the corresponding vanilla ChunkSectionLayer. Select the RenderType for the same layer,
 * including the translucent type retained by the shared 1.21.5 stand-in.
 */
public final class RenderTypeGroup {

    private RenderTypeGroup() {}

    public static RenderType block(net.neoforged.neoforge.client.RenderTypeGroup self) {
        return switch (self.block()) {
            case null -> null;
            case ChunkSectionLayer.SOLID -> RenderType.solid();
            case ChunkSectionLayer.CUTOUT_MIPPED -> RenderType.cutoutMipped();
            case ChunkSectionLayer.CUTOUT -> RenderType.cutout();
            case ChunkSectionLayer.TRANSLUCENT -> mmt.standin.net.minecraft.client.renderer.RenderType.translucent();
            case ChunkSectionLayer.TRIPWIRE -> RenderType.tripwire();
        };
    }
}
