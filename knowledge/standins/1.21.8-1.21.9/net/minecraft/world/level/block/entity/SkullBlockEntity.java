package mmt.standin.net.minecraft.world.level.block.entity;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ResolvableProfile;

/**
 * 1.21.8 set a skull's profile through setOwner. In 1.21.9 applying the PROFILE component
 * writes the same owner, which the renderer resolves as needed. Preserve the other components.
 */
public final class SkullBlockEntity {

    private SkullBlockEntity() {}

    public static void setOwner(net.minecraft.world.level.block.entity.SkullBlockEntity self, ResolvableProfile owner) {
        DataComponentPatch.Builder change = DataComponentPatch.builder();
        if (owner == null) {
            change.remove(DataComponents.PROFILE);
        } else {
            change.set(DataComponents.PROFILE, owner);
        }
        self.applyComponents(self.collectComponents(), change.build());
        self.setChanged();
    }
}
