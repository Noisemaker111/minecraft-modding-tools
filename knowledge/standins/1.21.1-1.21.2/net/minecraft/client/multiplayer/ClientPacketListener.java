package mmt.standin.net.minecraft.client.multiplayer;

import net.minecraft.world.item.crafting.RecipeManager;

/**
 * 1.21.1's ClientPacketListener.getRecipeManager() and recipeManager field on 1.21.2.
 *
 * Read from both releases: 1.21.1 kept a synced RecipeManager on ClientPacketListener. 1.21.2 stopped syncing full
 * recipes to clients; delegating to ClientLevel.getRecipeManager returns the live integrated server's RecipeManager in
 * singleplayer or an empty RecipeManager bound to the connection's RegistryAccess on a remote server.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ClientPacketListener#getRecipeManager was removed.
 */
public final class ClientPacketListener {

    private ClientPacketListener() {}

    public static RecipeManager getRecipeManager(net.minecraft.client.multiplayer.ClientPacketListener self) {
        net.minecraft.client.multiplayer.ClientLevel level = self.getLevel();
        if (level != null) {
            return ClientLevel.getRecipeManager(level);
        }
        return new RecipeManager(self.registryAccess());
    }

    public static RecipeManager recipeManager(net.minecraft.client.multiplayer.ClientPacketListener self) {
        return getRecipeManager(self);
    }
}
