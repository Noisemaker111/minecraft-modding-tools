package mmt.standin.net.neoforged.neoforge.event.entity.living;

import com.mojang.datafixers.util.Either;
import net.minecraft.world.entity.vehicle.MinecartSpawner;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;

/**
 * NeoForge 20.5.21-beta stores the BaseSpawner directly. In 20.6.144 FinalizeSpawnEvent
 * stores the block entity or minecart that owns it. Both vanilla owners keep getSpawner().
 */
public final class MobSpawnEvent$FinalizeSpawn {
    private MobSpawnEvent$FinalizeSpawn() {}

    public static BaseSpawner getSpawner(FinalizeSpawnEvent event) {
        Either owner = event.getSpawner();
        if (owner == null) {
            return null;
        }
        return (BaseSpawner) owner.map(
            block -> block instanceof SpawnerBlockEntity spawner ? spawner.getSpawner() : null,
            entity -> entity instanceof MinecartSpawner spawner ? spawner.getSpawner() : null);
    }
}
