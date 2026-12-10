package mmt.standin.net.minecraft.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 1.21.1's EntityRenderer on 1.21.2: the Entity-taking render, getRenderOffset, shouldShowName, renderNameTag and
 * getShadowRadius, both called on a renderer (the static methods) and overridden by a mod's renderer that extends it.
 *
 * Read from both releases: 1.21.2 draws an entity in two steps. EntityRenderDispatcher.render asks the renderer for its one
 * reused state (createRenderState(entity, partialTick): extractRenderState fills it from the entity), then calls
 * getRenderOffset(state), render(state, poseStack, buffers, light) and getShadowRadius(state); createRenderState() is the
 * new abstract method that makes the state. 1.21.1 passed the entity to each, and render took the yaw
 * LevelRenderer.renderEntity computed, Mth.lerp(partialTick, entity.yRotO, entity.getYRot()), and the partial tick.
 *
 * A mod's renderer extending this gets a plain EntityRenderState, and keeps the entity and partial tick its
 * extractRenderState was last given: the dispatcher draws on one thread, straight after extracting, as the game's own
 * reused state relies on. Each new state-taking method calls the old entity-taking one, which the mod may override, and
 * the old one's default is what 1.21.2's EntityRenderer does with the state: 1.21.1's render drew the leash and, where
 * shouldShowName held, the name tag, as 1.21.2's render(state) draws state.leashState and state.nameTag; its
 * getRenderOffset was Vec3.ZERO and getShadowRadius the shadowRadius field, as 1.21.2's are; its shouldShowName(entity)
 * is 1.21.2's shouldShowName(entity, distance) at the entity's distance from the camera. getTextureLocation(entity)
 * stays the abstract method a 1.21.1 renderer wrote.
 *
 * The static methods answer the old calls made on a renderer: through createRenderState(entity, partialTick), they reach
 * the renderer's real 1.21.2 methods.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): EntityRenderer methods now take EntityRenderState.
 */
public abstract class EntityRenderer extends net.minecraft.client.renderer.entity.EntityRenderer {

    private Entity entity;
    private float partialTick;
    private EntityRenderState state;

    protected EntityRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public EntityRenderState createRenderState() {
        return new EntityRenderState();
    }

    @Override
    public void extractRenderState(Entity entity, EntityRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        this.entity = entity;
        this.partialTick = partialTick;
        this.state = state;
    }

    public abstract ResourceLocation getTextureLocation(Entity entity);

    @Override
    public void render(EntityRenderState state, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        if (entity == null || state != this.state) {
            super.render(state, poseStack, bufferSource, packedLight);
            return;
        }
        render(entity, Mth.lerp(partialTick, entity.yRotO, entity.getYRot()), partialTick, poseStack, bufferSource, packedLight);
    }

    public void render(Entity entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        super.render(stateOf(entity, partialTick), poseStack, bufferSource, packedLight);
    }

    @Override
    public Vec3 getRenderOffset(EntityRenderState state) {
        if (entity == null || state != this.state) {
            return super.getRenderOffset(state);
        }
        return getRenderOffset(entity, partialTick);
    }

    public Vec3 getRenderOffset(Entity entity, float partialTick) {
        return super.getRenderOffset(stateOf(entity, partialTick));
    }

    @Override
    public boolean shouldShowName(Entity entity, double distanceToCameraSq) {
        return shouldShowName(entity);
    }

    protected boolean shouldShowName(Entity entity) {
        return super.shouldShowName(entity, entityRenderDispatcher.distanceToSqr(entity));
    }

    @Override
    public void renderNameTag(EntityRenderState state, Component displayName, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        if (entity == null || state != this.state) {
            super.renderNameTag(state, displayName, poseStack, bufferSource, packedLight);
            return;
        }
        renderNameTag(entity, displayName, poseStack, bufferSource, packedLight, partialTick);
    }

    protected void renderNameTag(Entity entity, Component displayName, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, float partialTick) {
        super.renderNameTag(stateOf(entity, partialTick), displayName, poseStack, bufferSource, packedLight);
    }

    @Override
    public float getShadowRadius(EntityRenderState state) {
        if (entity == null || state != this.state) {
            return super.getShadowRadius(state);
        }
        return getShadowRadius(entity);
    }

    protected float getShadowRadius(Entity entity) {
        return super.getShadowRadius(stateOf(entity, partialTick));
    }

    /** The state last extracted for entity, else one extracted for it now (a mod calling an old method itself). */
    private EntityRenderState stateOf(Entity entity, float partialTick) {
        if (entity == this.entity && state != null) {
            return state;
        }
        return createRenderState(entity, partialTick);
    }

    public static void render(net.minecraft.client.renderer.entity.EntityRenderer self, Entity entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        EntityRenderState state = self.createRenderState(entity, partialTick);
        self.render(state, poseStack, bufferSource, packedLight);
    }

    public static Vec3 getRenderOffset(net.minecraft.client.renderer.entity.EntityRenderer self, Entity entity, float partialTick) {
        return self.getRenderOffset(self.createRenderState(entity, partialTick));
    }

    public static void renderNameTag(net.minecraft.client.renderer.entity.EntityRenderer self, Entity entity, Component displayName, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, float partialTick) {
        self.renderNameTag(self.createRenderState(entity, partialTick), displayName, poseStack, bufferSource, packedLight);
    }
}
