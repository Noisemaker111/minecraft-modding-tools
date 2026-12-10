package mmt.standin.net.minecraft.client.renderer.entity;

import mmt.standin.net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * The 1.21.11 context kept a BlockRenderDispatcher for its renderers. The NeoForge 26.1 primer notes
 * that the context now takes a BlockModelResolver. Pass the resolver for the legacy dispatcher's
 * model manager and keep the supplied resources and the rest of the context unchanged.
 */
public final class EntityRendererProvider$Context {

    private EntityRendererProvider$Context() {}

    public static Context init(EntityRenderDispatcher entities, ItemModelResolver items, MapRenderer maps,
            BlockRenderDispatcher blocks, ResourceManager resources, EntityModelSet models, EquipmentAssetManager equipment,
            AtlasManager atlases, Font font, PlayerSkinRenderCache skins) {
        return new Context(entities, blocks.resolver(), items, maps, resources, models, equipment, atlases, font, skins);
    }
}
