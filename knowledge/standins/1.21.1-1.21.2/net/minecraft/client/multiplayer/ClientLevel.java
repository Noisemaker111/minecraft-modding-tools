package mmt.standin.net.minecraft.client.multiplayer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.item.crafting.RecipeManager;

/**
 * 1.21.1's ClientLevel.getRecipeManager() on 1.21.2.
 *
 * Read from both releases: 1.21.1 synced the full RecipeManager to clients and exposed it from ClientLevel.getRecipeManager().
 * 1.21.2 stopped syncing full recipes to clients (ClientLevel.recipeAccess() exposes only property sets and stonecutter
 * recipes). In singleplayer the integrated server holds the live RecipeManager; on a remote server where no client
 * RecipeManager exists, an empty RecipeManager bound to the level's RegistryAccess is returned.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ClientLevel#getRecipeManager was removed as recipes are no longer synced to clients.
 */
public final class ClientLevel {

    private ClientLevel() {}

    public static RecipeManager getRecipeManager(net.minecraft.client.multiplayer.ClientLevel self) {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) {
            return server.getRecipeManager();
        }
        return new RecipeManager(self.registryAccess());
    }
}
