package mmt.standin.net.minecraft.world.item;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;

/**
 * 1.19.3 ArmorItem took an equipment slot. In 1.19.4 the four armor types each carry that slot, and Items uses
 * the corresponding type for every vanilla armor item. Use that type for old constructors and subclass super calls.
 */
public class ArmorItem extends net.minecraft.world.item.ArmorItem {

    public ArmorItem(ArmorMaterial material, EquipmentSlot slot, Item.Properties properties) {
        super(material, type(slot), properties);
    }

    public static net.minecraft.world.item.ArmorItem init(ArmorMaterial material, EquipmentSlot slot, Item.Properties properties) {
        return new net.minecraft.world.item.ArmorItem(material, type(slot), properties);
    }

    private static Type type(EquipmentSlot slot) {
        return switch (slot) {
            case FEET -> Type.BOOTS;
            case LEGS -> Type.LEGGINGS;
            case CHEST -> Type.CHESTPLATE;
            case HEAD -> Type.HELMET;
            default -> throw new IllegalArgumentException("No armor type for " + slot);
        };
    }
}
