package mmt.standin.net.minecraft.world.inventory;

import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

/**
 * Both releases identify blocks and items with textures/atlas/blocks.png. 1.21.3's InventoryMenu
 * exposed a second constant for the atlas used by its slot sprites. 1.21.4 uses GUI sprites for those
 * slots and drops the alias, but keeps TextureAtlas.LOCATION_BLOCKS for the block and item atlas.
 */
public final class InventoryMenu {
    private InventoryMenu() {}

    public static ResourceLocation BLOCK_ATLAS() {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
