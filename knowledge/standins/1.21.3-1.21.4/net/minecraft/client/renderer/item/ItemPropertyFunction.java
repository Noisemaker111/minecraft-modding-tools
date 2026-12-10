package mmt.standin.net.minecraft.client.renderer.item;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 1.21.3's numeric item override callback. In 1.21.4 the client item model owns its predicates.
 * The old callback remains callable by code holding one. NeoForge's 1.21.4 primer (CC BY 4.0)
 * describes range dispatch as "the most similar to the previous item override system".
 */
@FunctionalInterface
public interface ItemPropertyFunction {
    float call(ItemStack stack, ClientLevel level, LivingEntity entity, int seed);
}
