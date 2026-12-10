package mmt.standin.net.minecraft.world.entity.item;

import java.util.UUID;

/**
 * 1.20.2's ItemEntity.setThrower stored the UUID even for an unloaded entity. 1.20.3 can cache an Entity alongside
 * that same UUID. Replace the UUID and clear the cache so getOwner resolves the new UUID on the server when available.
 * Fabric's 1.20.3 update post does not cover the setter.
 */
public final class ItemEntity {

    private ItemEntity() {}

    public static void setThrower(net.minecraft.world.entity.item.ItemEntity item, UUID thrower) {
        item.thrower = thrower;
        item.cachedThrower = null;
    }
}
