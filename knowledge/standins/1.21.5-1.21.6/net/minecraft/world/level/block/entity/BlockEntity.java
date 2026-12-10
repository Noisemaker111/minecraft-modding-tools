package mmt.standin.net.minecraft.world.level.block.entity;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.slf4j.Logger;

/**
 * 1.21.5's BlockEntity tag I/O on 1.21.6.
 *
 * Read from both releases: loadWithComponents and loadCustomOnly read an existing tag. The new equivalents read from
 * ValueInput; BlockEntity.loadStatic supplies a TagValueInput with the caller's registries. saveWithId writes custom
 * data, components and the type id, now through ValueOutput. saveCustomAndMetadata wrote custom data, type id and
 * coordinates. Use the new saveCustomOnly for the first part so components stay out of that tag.
 *
 * Agrees with NeoForge's 1.21.5 -> 1.21.6 primer
 * (https://github.com/neoforged/.github/blob/main/primers/1.21.6/index.md, CC BY 4.0):
 * "most methods that take in a CompoundTag now instead take in a ValueInput for read/load or ValueOutput for write/save".
 */
public final class BlockEntity {

    private static final Logger LOGGER = LogUtils.getLogger();

    private BlockEntity() {}

    public static void loadWithComponents(net.minecraft.world.level.block.entity.BlockEntity self, CompoundTag tag, HolderLookup.Provider registries) {
        try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(self.problemPath(), LOGGER)) {
            self.loadWithComponents(TagValueInput.create(problems, registries, tag));
        }
    }

    public static void loadCustomOnly(net.minecraft.world.level.block.entity.BlockEntity self, CompoundTag tag, HolderLookup.Provider registries) {
        try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(self.problemPath(), LOGGER)) {
            self.loadCustomOnly(TagValueInput.create(problems, registries, tag));
        }
    }

    public static CompoundTag saveWithId(net.minecraft.world.level.block.entity.BlockEntity self, HolderLookup.Provider registries) {
        try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(self.problemPath(), LOGGER)) {
            TagValueOutput output = TagValueOutput.createWithContext(problems, registries);
            self.saveWithId(output);
            return output.buildResult();
        }
    }

    public static CompoundTag saveCustomAndMetadata(net.minecraft.world.level.block.entity.BlockEntity self, HolderLookup.Provider registries) {
        CompoundTag tag = self.saveCustomOnly(registries);
        addEntityType(tag, self.getType());
        BlockPos pos = self.getBlockPos();
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        return tag;
    }

    public static void addEntityType(CompoundTag tag, BlockEntityType type) {
        try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(LOGGER)) {
            TagValueOutput output = TagValueOutput.createWithoutContext(problems);
            net.minecraft.world.level.block.entity.BlockEntity.addEntityType(output, type);
            Tag id = output.buildResult().get("id");
            if (id != null) {
                tag.put("id", id);
            }
        }
    }
}
