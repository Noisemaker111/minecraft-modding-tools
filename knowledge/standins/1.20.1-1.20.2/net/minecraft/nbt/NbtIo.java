package mmt.standin.net.minecraft.nbt;

import java.io.DataInput;
import java.io.IOException;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.StreamTagVisitor;

/**
 * 1.20.1 NbtIo.parse traversed the stream with the visitor without a caller-supplied byte quota.
 * 1.20.2 threads an NbtAccounter through the same traversal. Use its unlimited-heap form, as the
 * new release does when parsing a compressed stream without a separate byte budget.
 */
public final class NbtIo {

    private NbtIo() {}

    public static void parse(DataInput input, StreamTagVisitor visitor) throws IOException {
        net.minecraft.nbt.NbtIo.parse(input, visitor, NbtAccounter.unlimitedHeap());
    }
}
