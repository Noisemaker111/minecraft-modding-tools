package mmt.standin.net.minecraft.nbt;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

/**
 * 1.21.4's cursor-based SNBT parser on 1.21.5.
 *
 * 1.21.4 stores the caller's Brigadier reader in the parser and advances it by one value or compound.
 * 1.21.5 passes the reader to parseAsArgument or parseCompoundAsArgument for the same cursor-based operation.
 * The NeoForge 1.21.5 primer describes the replacement grammar and its expanded SNBT syntax.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class TagParser {

    private static final Map<net.minecraft.nbt.TagParser, StringReader> READERS =
        Collections.synchronizedMap(new WeakHashMap<>());

    private TagParser() {}

    public static net.minecraft.nbt.TagParser init(StringReader reader) {
        net.minecraft.nbt.TagParser parser = net.minecraft.nbt.TagParser.create(NbtOps.INSTANCE);
        READERS.put(parser, reader);
        return parser;
    }

    public static Tag readValue(net.minecraft.nbt.TagParser self) throws CommandSyntaxException {
        return (Tag) self.parseAsArgument(READERS.get(self));
    }

    public static CompoundTag readStruct(net.minecraft.nbt.TagParser self) throws CommandSyntaxException {
        return net.minecraft.nbt.TagParser.parseCompoundAsArgument(READERS.get(self));
    }
}
