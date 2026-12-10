package mmt.standin.net.minecraft.nbt;

import com.mojang.datafixers.DataFixer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.datafix.DataFixTypes;

/**
 * In 1.19.3 NbtUtils.update ran the selected data fix on a CompoundTag, defaulting the destination to the running
 * game's data version. In 1.19.4 DataFixTypes owns both overloads with the same fix, NbtOps and version arguments.
 */
public final class NbtUtils {

    private NbtUtils() {}

    public static CompoundTag update(DataFixer fixer, DataFixTypes type, CompoundTag tag, int fromVersion) {
        return type.updateToCurrentVersion(fixer, tag, fromVersion);
    }

    public static CompoundTag update(DataFixer fixer, DataFixTypes type, CompoundTag tag, int fromVersion, int toVersion) {
        return type.update(fixer, tag, fromVersion, toVersion);
    }
}
