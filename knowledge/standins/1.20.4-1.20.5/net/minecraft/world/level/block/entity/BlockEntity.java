package mmt.standin.net.minecraft.world.level.block.entity;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;

/**
 * 1.20.4's BlockEntity on 1.20.5.
 *
 * Read from both releases: saveWithoutMetadata() wrote the block entity's own data. saveWithId() also wrote its type ID,
 * and saveWithFullMetadata() also wrote its position. In 1.20.5 the three forms need the registries used to encode that
 * data. Pass the level's registryAccess() as the game does, or use the built-in registries for a detached block entity.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "saveAdditional, saveWithFullMetadata, saveWithId, saveWithoutMetadata, ... now takes in a HolderLookup$Provider".
 */
public final class BlockEntity {

    private BlockEntity() {}

    public static CompoundTag saveWithoutMetadata(net.minecraft.world.level.block.entity.BlockEntity self) {
        return self.saveWithoutMetadata(registries(self));
    }

    public static CompoundTag saveWithId(net.minecraft.world.level.block.entity.BlockEntity self) {
        return self.saveWithId(registries(self));
    }

    public static CompoundTag saveWithFullMetadata(net.minecraft.world.level.block.entity.BlockEntity self) {
        return self.saveWithFullMetadata(registries(self));
    }

    private static HolderLookup.Provider registries(net.minecraft.world.level.block.entity.BlockEntity self) {
        return self.getLevel() != null ? self.getLevel().registryAccess() : RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }
}
