package mmt.standin.net.minecraft.world.entity;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/**
 * 1.21.1's EntityType.Builder.build(String) on 1.21.2.
 *
 * Read from both releases: 1.21.1's EntityType.Builder.build(String id) accepted an entity id string (used for
 * DataFixer lookup when serialize is true). 1.21.2 changed build to take ResourceKey<EntityType<?>> (used for both
 * DataFixer lookup and default descriptionId/lootTable). Parsing the string into a ResourceKey under
 * Registries.ENTITY_TYPE preserves the exact id and DataFixer key.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): EntityType.Builder#build now takes ResourceKey<EntityType<?>>.
 */
public final class EntityType$Builder {

    private EntityType$Builder() {}

    public static EntityType build(EntityType.Builder self, String id) {
        ResourceLocation loc = id == null || id.isEmpty() ? ResourceLocation.withDefaultNamespace("unknown") : ResourceLocation.tryParse(id);
        if (loc == null) {
            loc = ResourceLocation.withDefaultNamespace("unknown");
        }
        return self.build(ResourceKey.create(Registries.ENTITY_TYPE, loc));
    }
}
