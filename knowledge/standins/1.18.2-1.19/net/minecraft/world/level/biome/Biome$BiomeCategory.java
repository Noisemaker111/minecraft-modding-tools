package mmt.standin.net.minecraft.world.level.biome;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** The 1.18.2 BiomeCategory enum and its serialized names. 1.19 removed the enum and uses biome tags. */
public enum Biome$BiomeCategory implements StringRepresentable {
    NONE("none"),
    TAIGA("taiga"),
    EXTREME_HILLS("extreme_hills"),
    JUNGLE("jungle"),
    MESA("mesa"),
    PLAINS("plains"),
    SAVANNA("savanna"),
    ICY("icy"),
    THEEND("the_end"),
    BEACH("beach"),
    FOREST("forest"),
    OCEAN("ocean"),
    DESERT("desert"),
    RIVER("river"),
    SWAMP("swamp"),
    MUSHROOM("mushroom"),
    NETHER("nether"),
    UNDERGROUND("underground"),
    MOUNTAIN("mountain");

    public static final Codec CODEC = StringRepresentable.fromEnum(Biome$BiomeCategory::values);

    private final String name;

    Biome$BiomeCategory(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public static Biome$BiomeCategory byName(String name) {
        for (Biome$BiomeCategory category : values()) {
            if (category.name.equals(name)) {
                return category;
            }
        }
        return null;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
