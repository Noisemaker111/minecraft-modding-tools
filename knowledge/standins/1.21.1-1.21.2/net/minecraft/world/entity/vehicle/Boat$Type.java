package mmt.standin.net.minecraft.world.entity.vehicle;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * 1.21.1's Boat.Type enum on 1.21.2.
 *
 * Read from both releases: 1.21.1 represented boat wood variants as the Boat.Type enum (OAK through BAMBOO, implementing
 * StringRepresentable with CODEC, getName(), getPlanks(), byId(int), byName(String)). 1.21.2 split each wood variant
 * into its own EntityType (OAK_BOAT, SPRUCE_BOAT, ..., BAMBOO_RAFT) and removed Boat.Type.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Boat.Type was removed as each wood type is now its own EntityType.
 */
public enum Boat$Type implements StringRepresentable {

    OAK(Blocks.OAK_PLANKS, "oak"),
    SPRUCE(Blocks.SPRUCE_PLANKS, "spruce"),
    BIRCH(Blocks.BIRCH_PLANKS, "birch"),
    JUNGLE(Blocks.JUNGLE_PLANKS, "jungle"),
    ACACIA(Blocks.ACACIA_PLANKS, "acacia"),
    CHERRY(Blocks.CHERRY_PLANKS, "cherry"),
    DARK_OAK(Blocks.DARK_OAK_PLANKS, "dark_oak"),
    MANGROVE(Blocks.MANGROVE_PLANKS, "mangrove"),
    BAMBOO(Blocks.BAMBOO_PLANKS, "bamboo");

    public static final StringRepresentable.EnumCodec CODEC = StringRepresentable.fromEnum(Boat$Type::values);

    private final Block planks;
    private final String name;

    Boat$Type(Block planks, String name) {
        this.planks = planks;
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }

    public String getName() {
        return this.name;
    }

    public Block getPlanks() {
        return this.planks;
    }

    @Override
    public String toString() {
        return this.name;
    }

    public static Boat$Type byId(int id) {
        Boat$Type[] all = values();
        return id >= 0 && id < all.length ? all[id] : OAK;
    }

    public static Boat$Type byName(String name) {
        for (Boat$Type type : values()) {
            if (type.name.equals(name)) {
                return type;
            }
        }
        return OAK;
    }
}
