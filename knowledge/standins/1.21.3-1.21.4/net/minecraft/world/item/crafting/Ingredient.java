package mmt.standin.net.minecraft.world.item.crafting;

import java.util.List;

/**
 * From both game jars: 1.21.3's items() copied its holder set into an immutable list in iteration order.
 * 1.21.4 exposes the same holder set as a stream. Materialize it in that order for the old list API.
 * NeoForge's 1.21.4 primer (CC BY 4.0) covers the Ingredient changes under net.minecraft.world.item.crafting.
 */
public final class Ingredient {
    private Ingredient() {}

    public static List items(net.minecraft.world.item.crafting.Ingredient self) {
        return self.items().toList();
    }
}
