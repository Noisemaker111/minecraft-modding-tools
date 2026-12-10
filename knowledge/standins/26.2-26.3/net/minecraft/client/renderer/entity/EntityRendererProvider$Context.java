package mmt.standin.net.minecraft.client.renderer.entity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * The 26.3 renderer context takes the new palette texture manager in addition to 26.2's existing dependencies.
 * Minecraft owns that manager and gives it to the dispatcher that builds contexts on reload. The palette metadata
 * section of the NeoForge 26.3 primer describes the new client texture palette support.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class EntityRendererProvider$Context {

    private EntityRendererProvider$Context() {}

    public static EntityRendererProvider.Context init(EntityRenderDispatcher dispatcher, BlockModelResolver blocks,
            ItemModelResolver items, MapRenderer maps, ResourceManager resources, EntityModelSet models,
            EquipmentAssetManager equipment, AtlasManager atlases, Font font, PlayerSkinRenderCache skins) {
        return new EntityRendererProvider.Context(dispatcher, blocks, items, maps, resources, models, equipment,
                atlases, font, skins, Minecraft.getInstance().getPalettedTextureManager());
    }
}
