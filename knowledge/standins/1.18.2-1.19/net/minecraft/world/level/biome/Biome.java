package mmt.standin.net.minecraft.world.level.biome;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;

/**
 * 1.18.2's Biome.getBiomeCategory(Holder) on 1.19.
 *
 * The old holder's biome carried a category in its definition. The vanilla categories below come from the
 * 1.18.2 Biomes bootstrap and its OverworldBiomes, NetherBiomes and EndBiomes factories. 1.19 dropped the
 * category from the codec. Preserve it for existing vanilla keys, use the matching categories for the new
 * mangrove swamp and deep dark, and use 1.19's biome tags for other holders that supply a category.
 */
public final class Biome {

    private Biome() {}

    public static Biome$BiomeCategory getBiomeCategory(Holder biome) {
        ResourceKey key = (ResourceKey) biome.unwrapKey().orElse(null);
        if (key != null && "minecraft".equals(key.location().getNamespace())) {
            Biome$BiomeCategory known = vanillaCategory(key.location().getPath());
            if (known != null) {
                return known;
            }
        }
        if (biome.is(BiomeTags.IS_NETHER)) {
            return Biome$BiomeCategory.NETHER;
        }
        if (biome.is(BiomeTags.IS_END)) {
            return Biome$BiomeCategory.THEEND;
        }
        if (biome.is(BiomeTags.IS_OCEAN)) {
            return Biome$BiomeCategory.OCEAN;
        }
        if (biome.is(BiomeTags.IS_BEACH)) {
            return Biome$BiomeCategory.BEACH;
        }
        if (biome.is(BiomeTags.IS_RIVER)) {
            return Biome$BiomeCategory.RIVER;
        }
        if (biome.is(BiomeTags.IS_MOUNTAIN)) {
            return Biome$BiomeCategory.MOUNTAIN;
        }
        if (biome.is(BiomeTags.IS_BADLANDS)) {
            return Biome$BiomeCategory.MESA;
        }
        if (biome.is(BiomeTags.IS_HILL)) {
            return Biome$BiomeCategory.EXTREME_HILLS;
        }
        if (biome.is(BiomeTags.IS_TAIGA)) {
            return Biome$BiomeCategory.TAIGA;
        }
        if (biome.is(BiomeTags.IS_JUNGLE)) {
            return Biome$BiomeCategory.JUNGLE;
        }
        if (biome.is(BiomeTags.IS_FOREST)) {
            return Biome$BiomeCategory.FOREST;
        }
        return Biome$BiomeCategory.NONE;
    }

    private static Biome$BiomeCategory vanillaCategory(String path) {
        return switch (path) {
            case "the_void" -> Biome$BiomeCategory.NONE;
            case "old_growth_pine_taiga", "old_growth_spruce_taiga", "taiga", "snowy_taiga" -> Biome$BiomeCategory.TAIGA;
            case "windswept_hills", "windswept_gravelly_hills", "windswept_forest" -> Biome$BiomeCategory.EXTREME_HILLS;
            case "jungle", "sparse_jungle", "bamboo_jungle" -> Biome$BiomeCategory.JUNGLE;
            case "badlands", "eroded_badlands", "wooded_badlands" -> Biome$BiomeCategory.MESA;
            case "plains", "sunflower_plains" -> Biome$BiomeCategory.PLAINS;
            case "savanna", "savanna_plateau", "windswept_savanna" -> Biome$BiomeCategory.SAVANNA;
            case "snowy_plains", "ice_spikes" -> Biome$BiomeCategory.ICY;
            case "the_end", "end_highlands", "end_midlands", "small_end_islands", "end_barrens" -> Biome$BiomeCategory.THEEND;
            case "beach", "snowy_beach", "stony_shore" -> Biome$BiomeCategory.BEACH;
            case "forest", "flower_forest", "birch_forest", "dark_forest",
                 "old_growth_birch_forest", "grove" -> Biome$BiomeCategory.FOREST;
            case "warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean", "ocean",
                 "deep_ocean", "cold_ocean", "deep_cold_ocean", "frozen_ocean", "deep_frozen_ocean" -> Biome$BiomeCategory.OCEAN;
            case "desert" -> Biome$BiomeCategory.DESERT;
            case "river", "frozen_river" -> Biome$BiomeCategory.RIVER;
            case "swamp", "mangrove_swamp" -> Biome$BiomeCategory.SWAMP;
            case "mushroom_fields" -> Biome$BiomeCategory.MUSHROOM;
            case "nether_wastes", "warped_forest", "crimson_forest", "soul_sand_valley", "basalt_deltas" -> Biome$BiomeCategory.NETHER;
            case "dripstone_caves", "lush_caves", "deep_dark" -> Biome$BiomeCategory.UNDERGROUND;
            case "meadow", "snowy_slopes", "frozen_peaks", "jagged_peaks", "stony_peaks" -> Biome$BiomeCategory.MOUNTAIN;
            default -> null;
        };
    }
}
