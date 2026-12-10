package mmt.standin.net.minecraft.world.level.saveddata;

import com.mojang.serialization.Codec;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * 1.21.4's SavedData serialization hook on top of 1.21.5's codec-based persistence.
 *
 * Both versions wrap the payload in "data" and write DataVersion. 1.21.5 takes the file name, factory, codec and
 * DataFixTypes together in SavedDataType. The codec passes the same compound and registries to the old callbacks.
 * The NeoForge 1.21.5 primer describes the switch from the save method to a codec.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public abstract class SavedData extends net.minecraft.world.level.saveddata.SavedData {

    public SavedData() {}

    public abstract CompoundTag save(CompoundTag tag, HolderLookup.Provider registries);

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("data", save(new CompoundTag(), registries));
        NbtUtils.addCurrentDataVersion(tag);
        setDirty(false);
        return tag;
    }

    public record Factory(Supplier constructor, BiFunction deserializer, DataFixTypes type) {

        public SavedDataType forId(String id, HolderLookup.Provider registries) {
            Codec codec = CompoundTag.CODEC.xmap(
                tag -> deserializer.apply(tag, registries),
                data -> ((SavedData) data).save(new CompoundTag(), registries)
            );
            return new SavedDataType(id, constructor, codec, type);
        }
    }
}
