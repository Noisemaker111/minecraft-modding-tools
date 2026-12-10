package mmt.standin.net.minecraft.client.renderer.item;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 1.21.3 clamped the callback's value to [0, 1] using Mth.clamp. 1.21.4 still has that clamp;
 * its client item range predicates now replace the old callbacks as described by the NeoForge 1.21.4 primer.
 */
@FunctionalInterface
public interface ClampedItemPropertyFunction extends ItemPropertyFunction {
    float unclampedCall(ItemStack stack, ClientLevel level, LivingEntity entity, int seed);

    @Override
    default float call(ItemStack stack, ClientLevel level, LivingEntity entity, int seed) {
        return Mth.clamp(unclampedCall(stack, level, entity, seed), 0.0F, 1.0F);
    }
}
