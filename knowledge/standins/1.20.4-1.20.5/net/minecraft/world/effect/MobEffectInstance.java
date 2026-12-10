package mmt.standin.net.minecraft.world.effect;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;

/**
 * 1.20.4's MobEffectInstance constructors on 1.20.5.
 *
 * Read from both releases: 1.20.4's constructors took the MobEffect, with the duration, amplifier and the ambient,
 * visible and icon flags each kept as given. 1.20.5's take a Holder<MobEffect> in its place and keep the rest as
 * before; an effect's holder is the registry's own reference for it (BuiltInRegistries.MOB_EFFECT.wrapAsHolder, what
 * MobEffects' fields are now), so the instance is the one the old constructor made.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "`net.minecraft.world.effect.MobEffectInstance` now takes in a `Holder<MobEffect>`".
 */
public final class MobEffectInstance {

    private MobEffectInstance() {}

    public static net.minecraft.world.effect.MobEffectInstance init(MobEffect effect) {
        return new net.minecraft.world.effect.MobEffectInstance(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect));
    }

    public static net.minecraft.world.effect.MobEffectInstance init(MobEffect effect, int duration) {
        return new net.minecraft.world.effect.MobEffectInstance(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect), duration);
    }

    public static net.minecraft.world.effect.MobEffectInstance init(MobEffect effect, int duration, int amplifier) {
        return new net.minecraft.world.effect.MobEffectInstance(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect), duration, amplifier);
    }

    public static net.minecraft.world.effect.MobEffectInstance init(MobEffect effect, int duration, int amplifier, boolean ambient, boolean visible) {
        return new net.minecraft.world.effect.MobEffectInstance(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect), duration, amplifier, ambient, visible);
    }

    public static net.minecraft.world.effect.MobEffectInstance init(MobEffect effect, int duration, int amplifier, boolean ambient, boolean visible, boolean showIcon) {
        return new net.minecraft.world.effect.MobEffectInstance(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect), duration, amplifier, ambient, visible, showIcon);
    }
}
