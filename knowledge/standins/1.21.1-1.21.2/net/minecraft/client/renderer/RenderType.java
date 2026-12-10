package mmt.standin.net.minecraft.client.renderer;

import net.minecraft.resources.ResourceLocation;

/**
 * 1.21.1's RenderType.entityTranslucentCull(ResourceLocation) and entityGlintDirect() on 1.21.2.
 *
 * Read from both releases: 1.21.2 removed entityTranslucentCull (unified into entityTranslucent) and entityGlintDirect
 * (unified into entityGlint).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): entityTranslucentCull and entityGlintDirect were removed.
 */
public final class RenderType {

    private RenderType() {}

    public static net.minecraft.client.renderer.RenderType entityTranslucentCull(ResourceLocation texture) {
        return net.minecraft.client.renderer.RenderType.entityTranslucent(texture);
    }

    public static net.minecraft.client.renderer.RenderType entityGlintDirect() {
        return net.minecraft.client.renderer.RenderType.entityGlint();
    }
}
