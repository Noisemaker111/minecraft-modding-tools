package mmt.standin.net.minecraft.server;

import mmt.standin.net.minecraft.world.level.storage.loot.LootDataManager;

/** 1.20.4 exposed the current loot data manager here. In 1.20.5 the reloadable registries own that data. */
public final class MinecraftServer {

    private MinecraftServer() {}

    public static LootDataManager getLootData(net.minecraft.server.MinecraftServer self) {
        return new LootDataManager(self.reloadableRegistries());
    }
}
