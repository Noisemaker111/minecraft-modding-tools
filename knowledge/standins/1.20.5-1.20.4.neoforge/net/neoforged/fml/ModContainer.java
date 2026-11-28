package mmt.standin.net.neoforged.fml;

import java.util.function.Supplier;

/**
 * FancyModLoader 3.0's ModContainer registration (NeoForge 20.5, FML 3.0.18) on FML 2.0 (NeoForge 20.4, FML 2.0.17),
 * for a port back.
 *
 * Read from both loaders' jars: 3.0's registerConfig(type, spec[, fileName]) skips an empty spec and otherwise adds
 * new ModConfig(type, spec, this[, fileName]) to the container, which is what 2.0's ModLoadingContext.registerConfig does
 * for the active container (its ModConfig constructor tracks itself in ConfigTracker in both), so 2.0's own method is
 * called with this container made the active one for the call. 3.0's
 * registerExtensionPoint(point, extension) keeps () -> extension, as 2.0's registerExtensionPoint(point, supplier) keeps
 * the supplier. A config screen factory is 3.0's IConfigScreenFactory, which 20.5's mod list reads under that class; 20.4's
 * mod list reads ConfigScreenHandler.ConfigScreenFactory (ConfigScreenHandler.getScreenFactoryFor), a record of the same
 * (minecraft, parent) -> screen function, so a factory registered under IConfigScreenFactory is kept under that record.
 * NeoForge's primers cover the game, not the loader; this follows the two loaders' own code.
 */
public final class ModContainer {

    private ModContainer() {}

    public static void registerConfig(net.neoforged.fml.ModContainer self, net.neoforged.fml.config.ModConfig.Type type, net.neoforged.fml.config.IConfigSpec spec) {
        net.neoforged.fml.ModLoadingContext context = net.neoforged.fml.ModLoadingContext.get();
        net.neoforged.fml.ModContainer was = context.getActiveContainer();
        context.setActiveContainer(self);
        try {
            context.registerConfig(type, spec);
        } finally {
            context.setActiveContainer(was);
        }
    }

    public static void registerConfig(net.neoforged.fml.ModContainer self, net.neoforged.fml.config.ModConfig.Type type, net.neoforged.fml.config.IConfigSpec spec, String fileName) {
        net.neoforged.fml.ModLoadingContext context = net.neoforged.fml.ModLoadingContext.get();
        net.neoforged.fml.ModContainer was = context.getActiveContainer();
        context.setActiveContainer(self);
        try {
            context.registerConfig(type, spec, fileName);
        } finally {
            context.setActiveContainer(was);
        }
    }

    public static void registerExtensionPoint(net.neoforged.fml.ModContainer self, Class point, net.neoforged.fml.IExtensionPoint extension) {
        registerExtensionPoint(self, point, (Supplier) () -> extension);
    }

    public static void registerExtensionPoint(net.neoforged.fml.ModContainer self, Class point, Supplier extension) {
        if (point == mmt.standin.net.neoforged.neoforge.client.gui.IConfigScreenFactory.class) {
            self.registerExtensionPoint(net.neoforged.neoforge.client.ConfigScreenHandler.ConfigScreenFactory.class, (Supplier) () -> Factories.record(extension));
        } else {
            self.registerExtensionPoint(point, extension);
        }
    }

    /** 20.4's record for a 20.5 factory: a nested class, so its methods answer no member of the old class. */
    public static final class Factories {

        private Factories() {}

        public static net.neoforged.neoforge.client.ConfigScreenHandler.ConfigScreenFactory record(Supplier extension) {
            mmt.standin.net.neoforged.neoforge.client.gui.IConfigScreenFactory factory = (mmt.standin.net.neoforged.neoforge.client.gui.IConfigScreenFactory) extension.get();
            return new net.neoforged.neoforge.client.ConfigScreenHandler.ConfigScreenFactory((java.util.function.BiFunction) (minecraft, parent) -> factory.createScreen((net.minecraft.client.Minecraft) minecraft, (net.minecraft.client.gui.screens.Screen) parent));
        }
    }
}
