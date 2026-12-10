package mmt.standin.net.minecraft.world.entity;

import java.util.UUID;
import net.minecraft.world.entity.EntityReference;

/**
 * 1.21.4's owner UUID accessors on 1.21.5.
 *
 * 1.21.4's getOwnerUUID and setOwnerUUID read and write a nullable UUID in synced entity data.
 * 1.21.5 reads and writes that same owner through a nullable EntityReference, even when the owner is unloaded.
 * The NeoForge 1.21.5 primer describes EntityReference as a wrapper storing an entity or its UUID.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class TamableAnimal {

    private TamableAnimal() {}

    public static UUID getOwnerUUID(net.minecraft.world.entity.TamableAnimal self) {
        EntityReference owner = self.getOwnerReference();
        return owner == null ? null : owner.getUUID();
    }

    public static void setOwnerUUID(net.minecraft.world.entity.TamableAnimal self, UUID owner) {
        self.setOwnerReference(owner == null ? null : new EntityReference(owner));
    }
}
