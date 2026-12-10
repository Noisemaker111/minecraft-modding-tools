package mmt.standin.net.minecraft.world.item.alchemy;

import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/**
 * In 1.20.4, Potion.byName used the defaulted potion registry and Potion.getName joined a prefix with the
 * potion's explicit name or registry path. In 1.20.5 the registry has no default, and the static getName
 * takes an optional holder. The empty potion is represented by an absent potion in the POTION_CONTENTS
 * component (NeoForge's 1.20.5 primer, "Data Components"). Keep the empty value for old callers.
 */
public final class Potion {

    private static final net.minecraft.world.item.alchemy.Potion EMPTY = new net.minecraft.world.item.alchemy.Potion("empty");

    private Potion() {}

    public static net.minecraft.world.item.alchemy.Potion byName(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        net.minecraft.world.item.alchemy.Potion potion = location == null ? null
            : (net.minecraft.world.item.alchemy.Potion) BuiltInRegistries.POTION.get(location);
        return potion == null ? EMPTY : potion;
    }

    public static String getName(net.minecraft.world.item.alchemy.Potion self, String prefix) {
        return net.minecraft.world.item.alchemy.Potion.getName(Optional.of(BuiltInRegistries.POTION.wrapAsHolder(self)), prefix);
    }
}
