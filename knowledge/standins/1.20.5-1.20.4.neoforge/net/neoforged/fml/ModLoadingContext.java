package mmt.standin.net.neoforged.fml;

import java.util.function.Supplier;

/**
 * FancyModLoader 3.0's ModLoadingContext.registerExtensionPoint (NeoForge 20.5, FML 3.0.18) on FML 2.0 (NeoForge 20.4,
 * FML 2.0.17), for a port back.
 *
 * Read from both loaders' jars: both keep the supplier under the class given, on the active container. A config screen
 * factory registered under 20.5's IConfigScreenFactory is kept as 20.4's ConfigScreenHandler.ConfigScreenFactory record,
 * the class 20.4's mod list reads (see the stand-in ModContainer). NeoForge's primers cover the game, not the loader.
 */
public final class ModLoadingContext {

    private ModLoadingContext() {}

    public static void registerExtensionPoint(net.neoforged.fml.ModLoadingContext self, Class point, Supplier extension) {
        ModContainer.registerExtensionPoint(self.getActiveContainer(), point, extension);
    }
}
