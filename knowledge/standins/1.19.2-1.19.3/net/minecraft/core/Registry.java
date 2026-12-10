package mmt.standin.net.minecraft.core;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;

/**
 * 1.19.2 Registry's built-in registry key fields moved to Registries in 1.19.3.
 * These aliases return the game's canonical ResourceKeys for the same registry locations.
 *
 * Fabric's 1.19.3 migration notes describe the split of Registry into registry keys and instances:
 * https://fabricmc.net/2022/11/24/1193.html
 */
public final class Registry {

    private Registry() {}

    public static ResourceKey ACTIVITY_REGISTRY() {
        return Registries.ACTIVITY;
    }

    public static ResourceKey ATTRIBUTE_REGISTRY() {
        return Registries.ATTRIBUTE;
    }

    public static ResourceKey BIOME_SOURCE_REGISTRY() {
        return Registries.BIOME_SOURCE;
    }

    public static ResourceKey BLOCK_ENTITY_TYPE_REGISTRY() {
        return Registries.BLOCK_ENTITY_TYPE;
    }

    public static ResourceKey BLOCK_PREDICATE_TYPE_REGISTRY() {
        return Registries.BLOCK_PREDICATE_TYPE;
    }

    public static ResourceKey BLOCK_STATE_PROVIDER_TYPE_REGISTRY() {
        return Registries.BLOCK_STATE_PROVIDER_TYPE;
    }

    public static ResourceKey CARVER_REGISTRY() {
        return Registries.CARVER;
    }

    public static ResourceKey CHUNK_GENERATOR_REGISTRY() {
        return Registries.CHUNK_GENERATOR;
    }

    public static ResourceKey CHUNK_STATUS_REGISTRY() {
        return Registries.CHUNK_STATUS;
    }

    public static ResourceKey COMMAND_ARGUMENT_TYPE_REGISTRY() {
        return Registries.COMMAND_ARGUMENT_TYPE;
    }

    public static ResourceKey CONDITION_REGISTRY() {
        return Registries.MATERIAL_CONDITION;
    }

    public static ResourceKey CUSTOM_STAT_REGISTRY() {
        return Registries.CUSTOM_STAT;
    }

    public static ResourceKey DENSITY_FUNCTION_TYPE_REGISTRY() {
        return Registries.DENSITY_FUNCTION_TYPE;
    }

    public static ResourceKey FEATURE_REGISTRY() {
        return Registries.FEATURE;
    }

    public static ResourceKey FEATURE_SIZE_TYPE_REGISTRY() {
        return Registries.FEATURE_SIZE_TYPE;
    }

    public static ResourceKey FLOAT_PROVIDER_TYPE_REGISTRY() {
        return Registries.FLOAT_PROVIDER_TYPE;
    }

    public static ResourceKey FOLIAGE_PLACER_TYPE_REGISTRY() {
        return Registries.FOLIAGE_PLACER_TYPE;
    }

    public static ResourceKey FROG_VARIANT_REGISTRY() {
        return Registries.FROG_VARIANT;
    }

    public static ResourceKey HEIGHT_PROVIDER_TYPE_REGISTRY() {
        return Registries.HEIGHT_PROVIDER_TYPE;
    }

    public static ResourceKey INT_PROVIDER_TYPE_REGISTRY() {
        return Registries.INT_PROVIDER_TYPE;
    }

    public static ResourceKey LOOT_ENTRY_REGISTRY() {
        return Registries.LOOT_POOL_ENTRY_TYPE;
    }

    public static ResourceKey LOOT_FUNCTION_REGISTRY() {
        return Registries.LOOT_FUNCTION_TYPE;
    }

    public static ResourceKey LOOT_ITEM_REGISTRY() {
        return Registries.LOOT_CONDITION_TYPE;
    }

    public static ResourceKey LOOT_NBT_PROVIDER_REGISTRY() {
        return Registries.LOOT_NBT_PROVIDER_TYPE;
    }

    public static ResourceKey LOOT_NUMBER_PROVIDER_REGISTRY() {
        return Registries.LOOT_NUMBER_PROVIDER_TYPE;
    }

    public static ResourceKey LOOT_SCORE_PROVIDER_REGISTRY() {
        return Registries.LOOT_SCORE_PROVIDER_TYPE;
    }

    public static ResourceKey MEMORY_MODULE_TYPE_REGISTRY() {
        return Registries.MEMORY_MODULE_TYPE;
    }

    public static ResourceKey MENU_REGISTRY() {
        return Registries.MENU;
    }

    public static ResourceKey MOB_EFFECT_REGISTRY() {
        return Registries.MOB_EFFECT;
    }

    public static ResourceKey PARTICLE_TYPE_REGISTRY() {
        return Registries.PARTICLE_TYPE;
    }

    public static ResourceKey PLACEMENT_MODIFIER_REGISTRY() {
        return Registries.PLACEMENT_MODIFIER_TYPE;
    }

    public static ResourceKey POS_RULE_TEST_REGISTRY() {
        return Registries.POS_RULE_TEST;
    }

    public static ResourceKey POSITION_SOURCE_TYPE_REGISTRY() {
        return Registries.POSITION_SOURCE_TYPE;
    }

    public static ResourceKey POTION_REGISTRY() {
        return Registries.POTION;
    }

    public static ResourceKey RECIPE_SERIALIZER_REGISTRY() {
        return Registries.RECIPE_SERIALIZER;
    }

    public static ResourceKey RECIPE_TYPE_REGISTRY() {
        return Registries.RECIPE_TYPE;
    }

    public static ResourceKey ROOT_PLACER_TYPE_REGISTRY() {
        return Registries.ROOT_PLACER_TYPE;
    }

    public static ResourceKey RULE_REGISTRY() {
        return Registries.MATERIAL_RULE;
    }

    public static ResourceKey RULE_TEST_REGISTRY() {
        return Registries.RULE_TEST;
    }

    public static ResourceKey SCHEDULE_REGISTRY() {
        return Registries.SCHEDULE;
    }

    public static ResourceKey SENSOR_TYPE_REGISTRY() {
        return Registries.SENSOR_TYPE;
    }

    public static ResourceKey SOUND_EVENT_REGISTRY() {
        return Registries.SOUND_EVENT;
    }

    public static ResourceKey STAT_TYPE_REGISTRY() {
        return Registries.STAT_TYPE;
    }

    public static ResourceKey STRUCTURE_PIECE_REGISTRY() {
        return Registries.STRUCTURE_PIECE;
    }

    public static ResourceKey STRUCTURE_PLACEMENT_TYPE_REGISTRY() {
        return Registries.STRUCTURE_PLACEMENT;
    }

    public static ResourceKey STRUCTURE_POOL_ELEMENT_REGISTRY() {
        return Registries.STRUCTURE_POOL_ELEMENT;
    }

    public static ResourceKey STRUCTURE_PROCESSOR_REGISTRY() {
        return Registries.STRUCTURE_PROCESSOR;
    }

    public static ResourceKey STRUCTURE_TYPE_REGISTRY() {
        return Registries.STRUCTURE_TYPE;
    }

    public static ResourceKey TREE_DECORATOR_TYPE_REGISTRY() {
        return Registries.TREE_DECORATOR_TYPE;
    }

    public static ResourceKey TRUNK_PLACER_TYPE_REGISTRY() {
        return Registries.TRUNK_PLACER_TYPE;
    }

    public static ResourceKey VILLAGER_PROFESSION_REGISTRY() {
        return Registries.VILLAGER_PROFESSION;
    }

    public static ResourceKey VILLAGER_TYPE_REGISTRY() {
        return Registries.VILLAGER_TYPE;
    }
}
