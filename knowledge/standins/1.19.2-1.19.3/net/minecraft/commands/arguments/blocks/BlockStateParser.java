package mmt.standin.net.minecraft.commands.arguments.blocks;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser.BlockResult;
import net.minecraft.core.Registry;

/**
 * 1.19.2's registry-taking parseForBlock overloads on 1.19.3. The old overloads made a holder lookup from the
 * supplied registry before parsing. The newer overloads accept that registry's lookup directly and keep the same
 * input and NBT flag, including the caller's cursor when a StringReader is supplied.
 */
public final class BlockStateParser {

    private BlockStateParser() {}

    public static BlockResult parseForBlock(Registry registry, String input, boolean allowNbt) throws CommandSyntaxException {
        return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(registry.asLookup(), input, allowNbt);
    }

    public static BlockResult parseForBlock(Registry registry, StringReader input, boolean allowNbt) throws CommandSyntaxException {
        return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(registry.asLookup(), input, allowNbt);
    }
}
