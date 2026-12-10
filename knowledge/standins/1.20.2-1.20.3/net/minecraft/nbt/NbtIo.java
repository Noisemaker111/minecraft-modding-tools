package mmt.standin.net.minecraft.nbt;

import java.io.File;
import java.io.IOException;
import net.minecraft.nbt.CompoundTag;

/**
 * Both releases' NbtIo use the same stream codecs. 1.20.2 opens a File and 1.20.3 opens a Path, including the absent-file
 * case where the uncompressed read returns null. Fabric's 1.20.3 update post does not discuss the file overloads.
 */
public final class NbtIo {

    private NbtIo() {}

    public static CompoundTag read(File file) throws IOException {
        return net.minecraft.nbt.NbtIo.read(file.toPath());
    }

    public static void write(CompoundTag tag, File file) throws IOException {
        net.minecraft.nbt.NbtIo.write(tag, file.toPath());
    }

    public static void writeCompressed(CompoundTag tag, File file) throws IOException {
        net.minecraft.nbt.NbtIo.writeCompressed(tag, file.toPath());
    }
}
