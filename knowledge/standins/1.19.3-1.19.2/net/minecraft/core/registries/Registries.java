package mmt.standin.net.minecraft.core.registries;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.19.3's Registries on 1.19.2: every registry key it holds, and its two dimension key conversions.
 *
 * Read from both releases: 1.19.3 moved the registry keys from Registry (BLOCK_REGISTRY, DIMENSION_REGISTRY ...) to
 * Registries (BLOCK, DIMENSION ...). Each is ResourceKey.createRegistryKey of one name in both releases, and all 80 of
 * 1.19.3's names are 1.19.2's. Each key here is made from its name as 1.19.3 makes it; 1.19.2's ResourceKey keeps one
 * key per name (its VALUES map), so it is the very key 1.19.2's Registry field holds. Made by name, not read from
 * those fields, a mod ported on to an older release that lacks a registry (1.18.2 has no CAT_VARIANT) still carries a
 * class that links; only a mod's use of that key meets the missing registry. levelStemToLevel and levelToLevelStem are
 * 1.19.3's code ("dimension" names both registries).
 *
 * No migration note names these keys: Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html) describes the
 * registry rework, and NeoForge's primers begin at 1.20.4 -> 1.20.5.
 */
public final class Registries {

    private Registries() {}

    public static ResourceKey ACTIVITY() {
        return key("activity");
    }

    public static ResourceKey ATTRIBUTE() {
        return key("attribute");
    }

    public static ResourceKey BANNER_PATTERN() {
        return key("banner_pattern");
    }

    public static ResourceKey BIOME_SOURCE() {
        return key("worldgen/biome_source");
    }

    public static ResourceKey BLOCK() {
        return key("block");
    }

    public static ResourceKey BLOCK_ENTITY_TYPE() {
        return key("block_entity_type");
    }

    public static ResourceKey BLOCK_PREDICATE_TYPE() {
        return key("block_predicate_type");
    }

    public static ResourceKey BLOCK_STATE_PROVIDER_TYPE() {
        return key("worldgen/block_state_provider_type");
    }

    public static ResourceKey CARVER() {
        return key("worldgen/carver");
    }

    public static ResourceKey CAT_VARIANT() {
        return key("cat_variant");
    }

    public static ResourceKey CHUNK_GENERATOR() {
        return key("worldgen/chunk_generator");
    }

    public static ResourceKey CHUNK_STATUS() {
        return key("chunk_status");
    }

    public static ResourceKey COMMAND_ARGUMENT_TYPE() {
        return key("command_argument_type");
    }

    public static ResourceKey CUSTOM_STAT() {
        return key("custom_stat");
    }

    public static ResourceKey DENSITY_FUNCTION_TYPE() {
        return key("worldgen/density_function_type");
    }

    public static ResourceKey ENCHANTMENT() {
        return key("enchantment");
    }

    public static ResourceKey ENTITY_TYPE() {
        return key("entity_type");
    }

    public static ResourceKey FEATURE() {
        return key("worldgen/feature");
    }

    public static ResourceKey FEATURE_SIZE_TYPE() {
        return key("worldgen/feature_size_type");
    }

    public static ResourceKey FLOAT_PROVIDER_TYPE() {
        return key("float_provider_type");
    }

    public static ResourceKey FLUID() {
        return key("fluid");
    }

    public static ResourceKey FOLIAGE_PLACER_TYPE() {
        return key("worldgen/foliage_placer_type");
    }

    public static ResourceKey FROG_VARIANT() {
        return key("frog_variant");
    }

    public static ResourceKey GAME_EVENT() {
        return key("game_event");
    }

    public static ResourceKey HEIGHT_PROVIDER_TYPE() {
        return key("height_provider_type");
    }

    public static ResourceKey INSTRUMENT() {
        return key("instrument");
    }

    public static ResourceKey INT_PROVIDER_TYPE() {
        return key("int_provider_type");
    }

    public static ResourceKey ITEM() {
        return key("item");
    }

    public static ResourceKey LOOT_CONDITION_TYPE() {
        return key("loot_condition_type");
    }

    public static ResourceKey LOOT_FUNCTION_TYPE() {
        return key("loot_function_type");
    }

    public static ResourceKey LOOT_NBT_PROVIDER_TYPE() {
        return key("loot_nbt_provider_type");
    }

    public static ResourceKey LOOT_NUMBER_PROVIDER_TYPE() {
        return key("loot_number_provider_type");
    }

    public static ResourceKey LOOT_POOL_ENTRY_TYPE() {
        return key("loot_pool_entry_type");
    }

    public static ResourceKey LOOT_SCORE_PROVIDER_TYPE() {
        return key("loot_score_provider_type");
    }

    public static ResourceKey MATERIAL_CONDITION() {
        return key("worldgen/material_condition");
    }

    public static ResourceKey MATERIAL_RULE() {
        return key("worldgen/material_rule");
    }

    public static ResourceKey MEMORY_MODULE_TYPE() {
        return key("memory_module_type");
    }

    public static ResourceKey MENU() {
        return key("menu");
    }

    public static ResourceKey MOB_EFFECT() {
        return key("mob_effect");
    }

    public static ResourceKey PAINTING_VARIANT() {
        return key("painting_variant");
    }

    public static ResourceKey PARTICLE_TYPE() {
        return key("particle_type");
    }

    public static ResourceKey PLACEMENT_MODIFIER_TYPE() {
        return key("worldgen/placement_modifier_type");
    }

    public static ResourceKey POINT_OF_INTEREST_TYPE() {
        return key("point_of_interest_type");
    }

    public static ResourceKey POSITION_SOURCE_TYPE() {
        return key("position_source_type");
    }

    public static ResourceKey POS_RULE_TEST() {
        return key("pos_rule_test");
    }

    public static ResourceKey POTION() {
        return key("potion");
    }

    public static ResourceKey RECIPE_SERIALIZER() {
        return key("recipe_serializer");
    }

    public static ResourceKey RECIPE_TYPE() {
        return key("recipe_type");
    }

    public static ResourceKey ROOT_PLACER_TYPE() {
        return key("worldgen/root_placer_type");
    }

    public static ResourceKey RULE_TEST() {
        return key("rule_test");
    }

    public static ResourceKey SCHEDULE() {
        return key("schedule");
    }

    public static ResourceKey SENSOR_TYPE() {
        return key("sensor_type");
    }

    public static ResourceKey SOUND_EVENT() {
        return key("sound_event");
    }

    public static ResourceKey STAT_TYPE() {
        return key("stat_type");
    }

    public static ResourceKey STRUCTURE_PIECE() {
        return key("worldgen/structure_piece");
    }

    public static ResourceKey STRUCTURE_PLACEMENT() {
        return key("worldgen/structure_placement");
    }

    public static ResourceKey STRUCTURE_POOL_ELEMENT() {
        return key("worldgen/structure_pool_element");
    }

    public static ResourceKey STRUCTURE_PROCESSOR() {
        return key("worldgen/structure_processor");
    }

    public static ResourceKey STRUCTURE_TYPE() {
        return key("worldgen/structure_type");
    }

    public static ResourceKey TREE_DECORATOR_TYPE() {
        return key("worldgen/tree_decorator_type");
    }

    public static ResourceKey TRUNK_PLACER_TYPE() {
        return key("worldgen/trunk_placer_type");
    }

    public static ResourceKey VILLAGER_PROFESSION() {
        return key("villager_profession");
    }

    public static ResourceKey VILLAGER_TYPE() {
        return key("villager_type");
    }

    public static ResourceKey BIOME() {
        return key("worldgen/biome");
    }

    public static ResourceKey CHAT_TYPE() {
        return key("chat_type");
    }

    public static ResourceKey CONFIGURED_CARVER() {
        return key("worldgen/configured_carver");
    }

    public static ResourceKey CONFIGURED_FEATURE() {
        return key("worldgen/configured_feature");
    }

    public static ResourceKey DENSITY_FUNCTION() {
        return key("worldgen/density_function");
    }

    public static ResourceKey DIMENSION_TYPE() {
        return key("dimension_type");
    }

    public static ResourceKey FLAT_LEVEL_GENERATOR_PRESET() {
        return key("worldgen/flat_level_generator_preset");
    }

    public static ResourceKey NOISE_SETTINGS() {
        return key("worldgen/noise_settings");
    }

    public static ResourceKey NOISE() {
        return key("worldgen/noise");
    }

    public static ResourceKey PLACED_FEATURE() {
        return key("worldgen/placed_feature");
    }

    public static ResourceKey STRUCTURE() {
        return key("worldgen/structure");
    }

    public static ResourceKey PROCESSOR_LIST() {
        return key("worldgen/processor_list");
    }

    public static ResourceKey STRUCTURE_SET() {
        return key("worldgen/structure_set");
    }

    public static ResourceKey TEMPLATE_POOL() {
        return key("worldgen/template_pool");
    }

    public static ResourceKey WORLD_PRESET() {
        return key("worldgen/world_preset");
    }

    public static ResourceKey DIMENSION() {
        return key("dimension");
    }

    public static ResourceKey LEVEL_STEM() {
        return key("dimension");
    }

    public static ResourceKey levelStemToLevel(ResourceKey stem) {
        return ResourceKey.create(key("dimension"), stem.location());
    }

    public static ResourceKey levelToLevelStem(ResourceKey level) {
        return ResourceKey.create(key("dimension"), level.location());
    }

    private static ResourceKey key(String name) {
        return ResourceKey.createRegistryKey(new ResourceLocation(name));
    }
}
