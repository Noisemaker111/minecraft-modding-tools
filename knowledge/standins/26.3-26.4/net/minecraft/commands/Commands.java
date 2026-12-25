package mmt.standin.net.minecraft.commands;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;

/**
 * 26.4 refuses brigadier's own argument types in a command: the game has one of each that it can send and parse, with the
 * same words and the same limits.
 */
public final class Commands {
    public static RequiredArgumentBuilder argument(String name, ArgumentType type) {
        return net.minecraft.commands.Commands.argument(name, Games.of(type));
    }

    /** The game's own type for one of brigadier's; any other type as it came. */
    public static final class Games {
        public static ArgumentType of(ArgumentType type) {
            if (type instanceof BoolArgumentType) {
                return BooleanArgument.bool();
            }
            if (type instanceof StringArgumentType) {
                StringArgumentType.StringType kind = ((StringArgumentType) type).getType();
                return kind == StringArgumentType.StringType.SINGLE_WORD ? StringArgument.word()
                    : kind == StringArgumentType.StringType.GREEDY_PHRASE ? StringArgument.greedyString() : StringArgument.string();
            }
            if (type instanceof IntegerArgumentType) {
                IntegerArgumentType of = (IntegerArgumentType) type;
                int min = of.getMinimum(), max = of.getMaximum();
                return max != Integer.MAX_VALUE ? IntegerArgument.integer(min, max) : min != Integer.MIN_VALUE ? IntegerArgument.integer(min) : IntegerArgument.integer();
            }
            if (type instanceof LongArgumentType) {
                LongArgumentType of = (LongArgumentType) type;
                long min = of.getMinimum(), max = of.getMaximum();
                return max != Long.MAX_VALUE ? LongArgument.longArg(min, max) : min != Long.MIN_VALUE ? LongArgument.longArg(min) : LongArgument.longArg();
            }
            if (type instanceof FloatArgumentType) {
                FloatArgumentType of = (FloatArgumentType) type;
                float min = of.getMinimum(), max = of.getMaximum();
                return max != Float.MAX_VALUE ? FloatArgument.floatArg(min, max) : min != -Float.MAX_VALUE ? FloatArgument.floatArg(min) : FloatArgument.floatArg();
            }
            if (type instanceof DoubleArgumentType) {
                DoubleArgumentType of = (DoubleArgumentType) type;
                double min = of.getMinimum(), max = of.getMaximum();
                return max != Double.MAX_VALUE ? DoubleArgument.doubleArg(min, max) : min != -Double.MAX_VALUE ? DoubleArgument.doubleArg(min) : DoubleArgument.doubleArg();
            }
            return type;
        }
    }
}
