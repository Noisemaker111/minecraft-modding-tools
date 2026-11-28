package mmt.standin.net.neoforged.neoforge.client.gui;

/**
 * NeoForge 20.5's IConfigScreenFactory (20.5.21-beta) on 20.4 (20.4.253), which does not have it, for a port back.
 *
 * Read from both loaders' jars: 20.5's IConfigScreenFactory is an extension point whose createScreen(minecraft,
 * modListScreen) makes a mod's config screen, read by the mods list under IConfigScreenFactory.class (getForMod). 20.4's
 * is the record ConfigScreenHandler.ConfigScreenFactory, a function of the same two values, read under that record's
 * class (ConfigScreenHandler.getScreenFactoryFor). The interface as it was; the stand-in ModContainer and
 * ModLoadingContext keep a factory registered under it as 20.4's record, and getForMod reads that record back.
 * NeoForge's primers cover the game, not the loader; this follows the two loaders' own code.
 */
public interface IConfigScreenFactory extends net.neoforged.fml.IExtensionPoint {

    net.minecraft.client.gui.screens.Screen createScreen(net.minecraft.client.Minecraft minecraft, net.minecraft.client.gui.screens.Screen modListScreen);

    static java.util.Optional getForMod(net.neoforged.neoforgespi.language.IModInfo mod) {
        return net.neoforged.neoforge.client.ConfigScreenHandler.getScreenFactoryFor(mod)
            .map(f -> (IConfigScreenFactory) (minecraft, parent) -> (net.minecraft.client.gui.screens.Screen) ((java.util.function.BiFunction) f).apply(minecraft, parent));
    }
}
