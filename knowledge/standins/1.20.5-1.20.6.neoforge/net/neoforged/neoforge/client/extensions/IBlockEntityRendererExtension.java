package mmt.standin.net.neoforged.neoforge.client.extensions;

import net.minecraft.world.phys.AABB;

/** The infinite culling bounds from NeoForge 20.5.21-beta's renderer extension, removed in 20.6.144. */
public final class IBlockEntityRendererExtension {
    private static final AABB INFINITE_EXTENT = new AABB(
        Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY,
        Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);

    private IBlockEntityRendererExtension() {}

    public static AABB INFINITE_EXTENT_AABB() {
        return INFINITE_EXTENT;
    }
}
