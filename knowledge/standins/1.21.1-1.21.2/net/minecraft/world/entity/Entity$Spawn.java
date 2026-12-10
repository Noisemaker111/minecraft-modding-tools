package mmt.standin.net.minecraft.world.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * 1.21.1's Entity.spawnAtLocation overloads on 1.21.2.
 *
 * Read in both releases: 1.21.1's spawnAtLocation returned null on the client and spawned an ItemEntity
 * on a ServerLevel; 1.21.2 takes the ServerLevel explicitly as the first argument.
 */
public final class Entity$Spawn {

    private Entity$Spawn() {}

    public static ItemEntity spawnAtLocation(Entity self, ItemLike item) {
        return self.level() instanceof ServerLevel server ? self.spawnAtLocation(server, item) : null;
    }

    public static ItemEntity spawnAtLocation(Entity self, ItemLike item, int height) {
        return self.level() instanceof ServerLevel server ? self.spawnAtLocation(server, item, height) : null;
    }

    public static ItemEntity spawnAtLocation(Entity self, ItemStack stack) {
        return self.level() instanceof ServerLevel server ? self.spawnAtLocation(server, stack) : null;
    }

    public static ItemEntity spawnAtLocation(Entity self, ItemStack stack, float height) {
        return self.level() instanceof ServerLevel server ? self.spawnAtLocation(server, stack, height) : null;
    }
}
