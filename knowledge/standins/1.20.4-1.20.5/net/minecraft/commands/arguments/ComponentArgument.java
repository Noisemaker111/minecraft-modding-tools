package mmt.standin.net.minecraft.commands.arguments;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlags;

/**
 * 1.20.4's ComponentArgument.textComponent() on 1.20.5.
 *
 * Read from both releases: 1.20.4's argument parsed a component's JSON with Component.Serializer, which read the items
 * a hover event named from the built-in item registry. 1.20.5's textComponent(context) parses with the registries the
 * command context holds (ComponentArgument keeps them as a HolderLookup.Provider). A context of the built-in registries,
 * every feature allowed (CommandBuildContext.simple), reads what 1.20.4 read; entries of a data pack registry, which
 * 1.20.4's parser never saw, are not there either.
 *
 * NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0) does not list this method; it is from the game's code alone.
 */
public final class ComponentArgument {

    private ComponentArgument() {}

    public static net.minecraft.commands.arguments.ComponentArgument textComponent() {
        return net.minecraft.commands.arguments.ComponentArgument.textComponent(CommandBuildContext.simple(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), FeatureFlags.REGISTRY.allFlags()));
    }
}
