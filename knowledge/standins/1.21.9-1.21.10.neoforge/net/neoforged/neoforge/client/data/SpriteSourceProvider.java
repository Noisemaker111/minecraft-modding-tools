package mmt.standin.net.neoforged.neoforge.client.data;

import net.minecraft.resources.ResourceLocation;

/**
 * The atlas definition IDs from NeoForge 21.9.16-beta's SpriteSourceProvider initializer.
 * 21.10.64 removes the constants and still takes the same IDs in SpriteSourceProvider.atlas.
 */
public final class SpriteSourceProvider {
    private static final ResourceLocation BLOCKS_ATLAS = ResourceLocation.withDefaultNamespace("blocks");
    private static final ResourceLocation BANNER_PATTERNS_ATLAS = ResourceLocation.withDefaultNamespace("banner_patterns");
    private static final ResourceLocation BEDS_ATLAS = ResourceLocation.withDefaultNamespace("beds");
    private static final ResourceLocation CHESTS_ATLAS = ResourceLocation.withDefaultNamespace("chests");
    private static final ResourceLocation SHIELD_PATTERNS_ATLAS = ResourceLocation.withDefaultNamespace("shield_patterns");
    private static final ResourceLocation SHULKER_BOXES_ATLAS = ResourceLocation.withDefaultNamespace("shulker_boxes");
    private static final ResourceLocation SIGNS_ATLAS = ResourceLocation.withDefaultNamespace("signs");
    private static final ResourceLocation MOB_EFFECTS_ATLAS = ResourceLocation.withDefaultNamespace("mob_effects");
    private static final ResourceLocation PAINTINGS_ATLAS = ResourceLocation.withDefaultNamespace("paintings");
    private static final ResourceLocation PARTICLES_ATLAS = ResourceLocation.withDefaultNamespace("particles");

    private SpriteSourceProvider() {}

    public static ResourceLocation BLOCKS_ATLAS() {
        return BLOCKS_ATLAS;
    }

    public static ResourceLocation BANNER_PATTERNS_ATLAS() {
        return BANNER_PATTERNS_ATLAS;
    }

    public static ResourceLocation BEDS_ATLAS() {
        return BEDS_ATLAS;
    }

    public static ResourceLocation CHESTS_ATLAS() {
        return CHESTS_ATLAS;
    }

    public static ResourceLocation SHIELD_PATTERNS_ATLAS() {
        return SHIELD_PATTERNS_ATLAS;
    }

    public static ResourceLocation SHULKER_BOXES_ATLAS() {
        return SHULKER_BOXES_ATLAS;
    }

    public static ResourceLocation SIGNS_ATLAS() {
        return SIGNS_ATLAS;
    }

    public static ResourceLocation MOB_EFFECTS_ATLAS() {
        return MOB_EFFECTS_ATLAS;
    }

    public static ResourceLocation PAINTINGS_ATLAS() {
        return PAINTINGS_ATLAS;
    }

    public static ResourceLocation PARTICLES_ATLAS() {
        return PARTICLES_ATLAS;
    }
}
