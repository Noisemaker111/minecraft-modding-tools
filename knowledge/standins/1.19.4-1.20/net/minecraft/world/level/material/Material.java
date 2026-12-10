package mmt.standin.net.minecraft.world.level.material;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The 1.19.4 Material constants, constructor and builder, with the original flags and map colors from Material.<clinit>.
 * Minecraft 1.20 removed the material objects from blocks and moved their flags to BlockBehaviour.Properties.
 * Fabric's 1.20 migration post makes the same distinction (https://fabricmc.net/2023/05/25/120.html).
 */
public final class Material {

    public static final Material AIR = new Builder(MapColor.NONE)
        .noCollider().notSolidBlocking().nonSolid().replaceable().build();
    public static final Material STRUCTURAL_AIR = new Builder(MapColor.NONE)
        .noCollider().notSolidBlocking().nonSolid().replaceable().build();
    public static final Material PORTAL = new Builder(MapColor.NONE)
        .noCollider().notSolidBlocking().nonSolid().notPushable().build();
    public static final Material CLOTH_DECORATION = new Builder(MapColor.WOOL)
        .noCollider().notSolidBlocking().nonSolid().flammable().build();
    public static final Material PLANT = new Builder(MapColor.PLANT)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().build();
    public static final Material WATER_PLANT = new Builder(MapColor.WATER)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().build();
    public static final Material REPLACEABLE_PLANT = new Builder(MapColor.PLANT)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().replaceable().flammable().build();
    public static final Material REPLACEABLE_FIREPROOF_PLANT = new Builder(MapColor.PLANT)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().replaceable().build();
    public static final Material REPLACEABLE_WATER_PLANT = new Builder(MapColor.WATER)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().replaceable().build();
    public static final Material WATER = new Builder(MapColor.WATER)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().replaceable().liquid().build();
    public static final Material BUBBLE_COLUMN = new Builder(MapColor.WATER)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().replaceable().liquid().build();
    public static final Material LAVA = new Builder(MapColor.FIRE)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().replaceable().liquid().build();
    public static final Material TOP_SNOW = new Builder(MapColor.SNOW)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().replaceable().build();
    public static final Material FIRE = new Builder(MapColor.NONE)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().replaceable().build();
    public static final Material DECORATION = new Builder(MapColor.NONE)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().build();
    public static final Material WEB = new Builder(MapColor.WOOL)
        .noCollider().notSolidBlocking().destroyOnPush().build();
    public static final Material SCULK = new Builder(MapColor.COLOR_BLACK).build();
    public static final Material BUILDABLE_GLASS = new Builder(MapColor.NONE).build();
    public static final Material CLAY = new Builder(MapColor.CLAY).build();
    public static final Material DIRT = new Builder(MapColor.DIRT).build();
    public static final Material GRASS = new Builder(MapColor.GRASS).build();
    public static final Material ICE_SOLID = new Builder(MapColor.ICE).build();
    public static final Material SAND = new Builder(MapColor.SAND).build();
    public static final Material SPONGE = new Builder(MapColor.COLOR_YELLOW).build();
    public static final Material SHULKER_SHELL = new Builder(MapColor.COLOR_PURPLE).build();
    public static final Material WOOD = new Builder(MapColor.WOOD)
        .flammable().build();
    public static final Material NETHER_WOOD = new Builder(MapColor.WOOD).build();
    public static final Material BAMBOO_SAPLING = new Builder(MapColor.WOOD)
        .flammable().destroyOnPush().noCollider().build();
    public static final Material BAMBOO = new Builder(MapColor.WOOD)
        .flammable().destroyOnPush().build();
    public static final Material WOOL = new Builder(MapColor.WOOL)
        .flammable().build();
    public static final Material EXPLOSIVE = new Builder(MapColor.FIRE)
        .flammable().notSolidBlocking().build();
    public static final Material LEAVES = new Builder(MapColor.PLANT)
        .flammable().notSolidBlocking().destroyOnPush().build();
    public static final Material GLASS = new Builder(MapColor.NONE)
        .notSolidBlocking().build();
    public static final Material ICE = new Builder(MapColor.ICE)
        .notSolidBlocking().build();
    public static final Material CACTUS = new Builder(MapColor.PLANT)
        .notSolidBlocking().destroyOnPush().build();
    public static final Material STONE = new Builder(MapColor.STONE).build();
    public static final Material METAL = new Builder(MapColor.METAL).build();
    public static final Material SNOW = new Builder(MapColor.SNOW).build();
    public static final Material HEAVY_METAL = new Builder(MapColor.METAL)
        .notPushable().build();
    public static final Material BARRIER = new Builder(MapColor.NONE)
        .notPushable().build();
    public static final Material PISTON = new Builder(MapColor.STONE)
        .notPushable().build();
    public static final Material MOSS = new Builder(MapColor.PLANT)
        .destroyOnPush().build();
    public static final Material VEGETABLE = new Builder(MapColor.PLANT)
        .destroyOnPush().build();
    public static final Material EGG = new Builder(MapColor.PLANT)
        .destroyOnPush().build();
    public static final Material CAKE = new Builder(MapColor.NONE)
        .destroyOnPush().build();
    public static final Material AMETHYST = new Builder(MapColor.COLOR_PURPLE).build();
    public static final Material POWDER_SNOW = new Builder(MapColor.SNOW)
        .nonSolid().noCollider().build();
    public static final Material FROGSPAWN = new Builder(MapColor.WATER)
        .noCollider().notSolidBlocking().nonSolid().destroyOnPush().build();
    public static final Material FROGLIGHT = new Builder(MapColor.NONE).build();
    public static final Material DECORATED_POT = new Builder(MapColor.TERRACOTTA_RED)
        .destroyOnPush().build();

    private final MapColor color;
    private final boolean liquid;
    private final boolean solid;
    private final boolean blocksMotion;
    private final boolean solidBlocking;
    private final boolean flammable;
    private final boolean replaceable;
    private final PushReaction pushReaction;

    public Material(MapColor color, boolean liquid, boolean solid, boolean blocksMotion, boolean solidBlocking,
                    boolean flammable, boolean replaceable, PushReaction pushReaction) {
        this.color = color;
        this.liquid = liquid;
        this.solid = solid;
        this.blocksMotion = blocksMotion;
        this.solidBlocking = solidBlocking;
        this.flammable = flammable;
        this.replaceable = replaceable;
        this.pushReaction = pushReaction;
    }

    public boolean isLiquid() {
        return liquid;
    }

    public boolean isSolid() {
        return solid;
    }

    public boolean blocksMotion() {
        return blocksMotion;
    }

    public boolean isSolidBlocking() {
        return solidBlocking;
    }

    public boolean isFlammable() {
        return flammable;
    }

    public boolean isReplaceable() {
        return replaceable;
    }

    public PushReaction getPushReaction() {
        return pushReaction;
    }

    public MapColor getColor() {
        return color;
    }

    /**
     * Applies the settings formerly read from a material when constructing a block. 1.20 merges blocksMotion into
     * legacy solidity, with exceptions for vanilla cobweb and bamboo saplings. Keep the old solidity and use the
     * original, independent blocksMotion flag for the default suffocation and view predicates.
     */
    public <P extends BlockBehaviour.Properties> P applyTo(P properties) {
        properties.mapColor(color);
        properties.pushReaction(pushReaction);
        properties.instrument(instrument());
        if (liquid) {
            properties.liquid();
        }
        if (flammable) {
            properties.ignitedByLava();
        }
        if (replaceable) {
            properties.replaceable();
        }
        if (solid) {
            properties.forceSolidOn();
        } else {
            properties.forceSolidOff();
        }
        properties.isRedstoneConductor((state, level, pos) ->
            solidBlocking && state.isCollisionShapeFullBlock(level, pos));
        properties.isSuffocating((state, level, pos) ->
            blocksMotion && state.isCollisionShapeFullBlock(level, pos));
        properties.isViewBlocking((state, level, pos) ->
            blocksMotion && state.isCollisionShapeFullBlock(level, pos));
        return properties;
    }

    private NoteBlockInstrument instrument() {
        if (this == STONE) {
            return NoteBlockInstrument.BASEDRUM;
        }
        if (this == SAND) {
            return NoteBlockInstrument.SNARE;
        }
        if (this == GLASS) {
            return NoteBlockInstrument.HAT;
        }
        if (this == WOOD || this == NETHER_WOOD) {
            return NoteBlockInstrument.BASS;
        }
        return NoteBlockInstrument.HARP;
    }

    public static class Builder {
        private final MapColor color;
        private boolean liquid;
        private boolean solid = true;
        private boolean blocksMotion = true;
        private boolean solidBlocking = true;
        private boolean flammable;
        private boolean replaceable;
        private PushReaction pushReaction = PushReaction.NORMAL;

        public Builder(MapColor color) {
            this.color = color;
        }

        public Builder liquid() {
            liquid = true;
            return this;
        }

        public Builder nonSolid() {
            solid = false;
            return this;
        }

        public Builder noCollider() {
            blocksMotion = false;
            return this;
        }

        Builder notSolidBlocking() {
            solidBlocking = false;
            return this;
        }

        protected Builder flammable() {
            flammable = true;
            return this;
        }

        public Builder replaceable() {
            replaceable = true;
            return this;
        }

        protected Builder destroyOnPush() {
            pushReaction = PushReaction.DESTROY;
            return this;
        }

        protected Builder notPushable() {
            pushReaction = PushReaction.BLOCK;
            return this;
        }

        public Material build() {
            return new Material(color, liquid, solid, blocksMotion, solidBlocking, flammable, replaceable, pushReaction);
        }
    }
}
