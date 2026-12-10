package mmt.standin.net.minecraft.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * In 1.21.3 getModel resolved overrides before render selected a display context. 1.21.4's resolver produces
 * one or more layers for a particular context. Expose the first layer's model for context-free queries and
 * retain the original inputs so rendering can resolve every layer in the actual context, including special models.
 * The old render overload also took explicit baked models. Keep that model and the item's resolved tint and foil.
 * NeoForge's 1.21.4 primer (CC BY 4.0) describes gathering an ItemStackRenderState with ItemModelResolver and
 * rendering that state with ItemStackRenderState#render.
 */
public final class ItemRenderer {
    private ItemRenderer() {}

    public static BakedModel getModel(net.minecraft.client.renderer.entity.ItemRenderer self, ItemStack stack,
            Level level, LivingEntity entity, int seed) {
        ItemStackRenderState state = new ItemStackRenderState();
        self.resolver.updateForTopItem(state, stack, ItemDisplayContext.NONE, false, level, entity, seed);
        if (state.isEmpty()) {
            return Minecraft.getInstance().getModelManager().getMissingModel();
        }
        ItemStackRenderState.LayerRenderState first = state.firstLayer();
        return new ResolvedModel(first.model, first.specialRenderer != null, level, entity, seed);
    }

    public static void render(net.minecraft.client.renderer.entity.ItemRenderer self, ItemStack stack,
            ItemDisplayContext context, boolean leftHand, PoseStack poses, MultiBufferSource buffers,
            int light, int overlay, BakedModel model) {
        if (stack.isEmpty()) {
            return;
        }
        if (model instanceof ResolvedModel resolved) {
            self.renderStatic(resolved.entity(), stack, context, leftHand, poses, buffers,
                    resolved.level(), light, overlay, resolved.seed());
            return;
        }
        ItemStackRenderState state = new ItemStackRenderState();
        self.resolver.updateForTopItem(state, stack, context, leftHand, null, null, 0);
        ItemStackRenderState.LayerRenderState layer = state.isEmpty() ? state.newLayer() : state.firstLayer();
        state.activeLayerCount = 1;
        layer.specialRenderer = null;
        layer.setupBlockModel(model, ItemBlockRenderTypes.getRenderType(stack));
        state.render(poses, buffers, light, overlay);
    }

    public record ResolvedModel(BakedModel delegate, boolean special, Level level, LivingEntity entity, int seed)
            implements BakedModel {
        @Override
        public List getQuads(BlockState state, Direction side, RandomSource random) {
            return delegate.getQuads(state, side, random);
        }

        @Override
        public boolean useAmbientOcclusion() {
            return delegate.useAmbientOcclusion();
        }

        @Override
        public boolean isGui3d() {
            return delegate.isGui3d();
        }

        @Override
        public boolean usesBlockLight() {
            return delegate.usesBlockLight();
        }

        @Override
        public TextureAtlasSprite getParticleIcon() {
            return delegate.getParticleIcon();
        }

        @Override
        public ItemTransforms getTransforms() {
            return delegate.getTransforms();
        }
    }
}
