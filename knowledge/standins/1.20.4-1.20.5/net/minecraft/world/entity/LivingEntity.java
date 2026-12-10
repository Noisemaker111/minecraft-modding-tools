package mmt.standin.net.minecraft.world.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * 1.20.4's LivingEntity on 1.20.5.
 *
 * Read from both releases: 1.20.4's broadcastBreakEvent(hand) was broadcastBreakEvent of the hand's slot (MAINHAND for
 * the main hand, else OFFHAND). 1.20.5 dropped the hand form and keeps broadcastBreakEvent(slot) and
 * LivingEntity.getSlotForHand(hand), the same choice of slot.
 *
 * hasEffect, getEffect and removeEffect took the MobEffect in 1.20.4 and look it up in activeEffects; 1.20.5 keys
 * activeEffects by Holder<MobEffect> and takes the holder. An effect's holder is the registry's own reference for it
 * (BuiltInRegistries.MOB_EFFECT.wrapAsHolder, what MobEffects' fields are now), the key the map holds, so the same
 * lookups answer.
 *
 * NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0) does not list these methods; they are from the game's code alone.
 */
public final class LivingEntity {

    private LivingEntity() {}

    public static void broadcastBreakEvent(net.minecraft.world.entity.LivingEntity self, InteractionHand hand) {
        self.broadcastBreakEvent(net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
    }

    public static boolean hasEffect(net.minecraft.world.entity.LivingEntity self, MobEffect effect) {
        return self.hasEffect(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect));
    }

    public static MobEffectInstance getEffect(net.minecraft.world.entity.LivingEntity self, MobEffect effect) {
        return self.getEffect(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect));
    }

    public static boolean removeEffect(net.minecraft.world.entity.LivingEntity self, MobEffect effect) {
        return self.removeEffect(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect));
    }
}
