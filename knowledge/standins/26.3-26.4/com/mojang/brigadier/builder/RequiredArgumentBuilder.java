package mmt.standin.com.mojang.brigadier.builder;

import com.mojang.brigadier.arguments.ArgumentType;
import mmt.standin.net.minecraft.commands.Commands;

/** An argument built with brigadier itself reaches the same command tree, so it takes the game's own type too (Commands). */
public final class RequiredArgumentBuilder {
    public static com.mojang.brigadier.builder.RequiredArgumentBuilder argument(String name, ArgumentType type) {
        return com.mojang.brigadier.builder.RequiredArgumentBuilder.argument(name, Commands.Games.of(type));
    }
}
