package mmt.standin.net.minecraft.world.level.storage;

import mmt.standin.net.minecraft.world.level.saveddata.SavedData.Factory;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 1.21.4's DimensionDataStorage factory-and-name lookups on 1.21.5.
 *
 * 1.21.4 keyed the loaded data by file name and used the storage's registries to deserialize it.
 * 1.21.5 keys the same cache by SavedDataType, whose equality and hash code use the file name. The
 * NeoForge 1.21.5 primer describes the move from the factory-and-name pair to SavedDataType.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class DimensionDataStorage {

    private DimensionDataStorage() {}

    public static SavedData computeIfAbsent(net.minecraft.world.level.storage.DimensionDataStorage self, Factory factory, String id) {
        return self.computeIfAbsent(factory.forId(id, self.registries));
    }

    public static SavedData get(net.minecraft.world.level.storage.DimensionDataStorage self, Factory factory, String id) {
        return self.get(factory.forId(id, self.registries));
    }
}
