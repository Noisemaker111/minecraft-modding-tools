package mmt.standin.net.minecraft.server;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;

/**
 * 1.21.1's ReloadableServerRegistries.Holder.get() on 1.21.2 (Fabric).
 *
 * Read from both releases: 1.21.1's Holder kept the server's composite RegistryAccess.Frozen and returned it from
 * get(). 1.21.2's Holder keeps a HolderLookup.Provider and exposes it via lookup() (which is the server's composite
 * RegistryAccess.Frozen when loaded by ReloadableServerRegistries.reload). If lookup() is already a
 * RegistryAccess.Frozen we return it directly; otherwise we fall back to the running dedicated server via
 * FabricLoader.getInstance().getGameInstance().
 *
 * NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0) notes that ReloadableServerRegistries#reload returns a $LoadResult; Holder.get() is from the game's code alone.
 */
public final class ReloadableServerRegistries$Holder {

    private ReloadableServerRegistries$Holder() {}

    public static RegistryAccess.Frozen get(net.minecraft.server.ReloadableServerRegistries.Holder self) {
        Object lookup = self.lookup();
        if (lookup instanceof RegistryAccess.Frozen frozen) {
            return frozen;
        }
        Object game = FabricLoader.getInstance().getGameInstance();
        if (game instanceof MinecraftServer server) {
            return server.registryAccess();
        }
        throw new IllegalStateException("ReloadableServerRegistries.Holder.get() needs a RegistryAccess.Frozen or running server on 1.21.2");
    }
}
