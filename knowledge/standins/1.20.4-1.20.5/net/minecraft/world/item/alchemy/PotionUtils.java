package mmt.standin.net.minecraft.world.item.alchemy;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;

/**
 * 1.20.4's PotionUtils effect and color queries on 1.20.5.
 * PotionUtils read the potion, custom color, and custom effects from NBT. PotionContents holds all three in the
 * POTION_CONTENTS component (see NeoForge's 1.20.5 primer, "Data Components"). Keep the old RGB color and its
 * two defaults: a stack without a potion used the empty potion color and a potion without effects used the water color.
 * Custom effects were decoded from NBT on each read. Use PotionContents.customEffects(), which copies the instances,
 * so callers can edit that list's effects without changing the stack's component.
 * The raw-tag overloads still take 1.20.4's Potion and custom_potion_effects keys. Both releases decode effect
 * entries by resource ID and use the same keys for duration, amplifier, visibility and hidden effects.
 */
public final class PotionUtils {

    private PotionUtils() {}

    public static List getMobEffects(ItemStack stack) {
        PotionContents potion = contents(stack);
        List effects = new ArrayList();
        if (potion.potion().isPresent()) {
            Potion base = (Potion) ((Holder) potion.potion().get()).value();
            effects.addAll(base.getEffects());
        }
        effects.addAll(potion.customEffects());
        return effects;
    }

    public static List getCustomEffects(ItemStack stack) {
        return new ArrayList(contents(stack).customEffects());
    }

    public static Potion getPotion(ItemStack stack) {
        Optional potion = contents(stack).potion();
        return potion.isPresent()
            ? (Potion) ((Holder) potion.get()).value()
            : mmt.standin.net.minecraft.world.item.alchemy.Potion.byName("minecraft:empty");
    }

    public static Potion getPotion(CompoundTag tag) {
        return mmt.standin.net.minecraft.world.item.alchemy.Potion.byName(tag == null ? "minecraft:empty" : tag.getString("Potion"));
    }

    public static List getAllEffects(CompoundTag tag) {
        List effects = new ArrayList(getPotion(tag).getEffects());
        if (tag != null) {
            ListTag custom = tag.getList("custom_potion_effects", Tag.TAG_COMPOUND);
            for (int i = 0; i < custom.size(); i++) {
                MobEffectInstance effect = MobEffectInstance.load(custom.getCompound(i));
                if (effect != null) {
                    effects.add(effect);
                }
            }
        }
        return effects;
    }

    public static int getColor(ItemStack stack) {
        PotionContents potion = contents(stack);
        if (potion.customColor().isPresent()) {
            return (int) potion.customColor().get();
        }
        return potion.potion().isEmpty() ? 16253176 : getColor(getMobEffects(stack));
    }

    public static int getColor(Collection effects) {
        if (effects.isEmpty()) {
            return 3694022;
        }
        float red = 0;
        float green = 0;
        float blue = 0;
        int totalWeight = 0;
        for (Object value : effects) {
            MobEffectInstance effect = (MobEffectInstance) value;
            if (!effect.isVisible()) {
                continue;
            }
            int color = ((MobEffect) effect.getEffect().value()).getColor();
            int weight = effect.getAmplifier() + 1;
            red += weight * ((color >> 16) & 255) / 255.0f;
            green += weight * ((color >> 8) & 255) / 255.0f;
            blue += weight * (color & 255) / 255.0f;
            totalWeight += weight;
        }
        if (totalWeight == 0) {
            return 0;
        }
        return (int) (red / totalWeight * 255) << 16
            | (int) (green / totalWeight * 255) << 8
            | (int) (blue / totalWeight * 255);
    }

    private static PotionContents contents(ItemStack stack) {
        return (PotionContents) stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    }
}
