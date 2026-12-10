package mmt.standin.net.fabricmc.fabric.api.itemgroup.v1;

import java.util.Map;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;

/**
 * Fabric API 0.87.2's item group events on 0.83.0 for Minecraft 1.20. The old tab overload looked up the
 * event by the tab's id. Fabric's 1.20 migration post (https://fabricmc.net/2023/05/25/120.html) describes
 * the move to registry keys. The old vanilla ids come from Fabric API's MinecraftItemGroups.
 */
public final class ItemGroupEvents {
    private static final Map<String, String> VANILLA_KEYS = Map.of(
        "natural", "natural_blocks",
        "functional", "functional_blocks",
        "redstone", "redstone_blocks",
        "tools", "tools_and_utilities",
        "food_and_drink", "food_and_drinks",
        "op", "op_blocks");

    private ItemGroupEvents() {}

    public static Event modifyEntriesEvent(CreativeModeTab tab) {
        return net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(key(tab));
    }

    public static Event modifyEntriesEvent(ResourceLocation id) {
        ResourceLocation location = id;
        if (id.getNamespace().equals("minecraft")) {
            location = new ResourceLocation(VANILLA_KEYS.getOrDefault(id.getPath(), id.getPath()));
        }
        return net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, location));
    }

    static ResourceKey key(CreativeModeTab tab) {
        ResourceKey key = (ResourceKey) BuiltInRegistries.CREATIVE_MODE_TAB.getResourceKey(tab).orElse(null);
        if (key == null) {
            throw new IllegalStateException("Unregistered creative tab: " + tab.getDisplayName().getString());
        }
        return key;
    }

    static ResourceLocation oldId(CreativeModeTab tab) {
        ResourceLocation location = key(tab).location();
        if (location.getNamespace().equals("minecraft")) {
            for (Map.Entry<String, String> alias : VANILLA_KEYS.entrySet()) {
                if (alias.getValue().equals(location.getPath())) {
                    return new ResourceLocation(alias.getKey());
                }
            }
        }
        return location;
    }
}
