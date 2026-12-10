package mmt.standin.net.fabricmc.fabric.api.client.itemgroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/**
 * Fabric 0.77.0+1.19.2's builder on 0.76.1+1.19.3's FabricItemGroup.builder(id).
 * The new builder gives the tab the same identifier and translation key. A legacy item
 * callback can still produce its ordered list, which becomes the new tab's displayed entries.
 * The old Item.Properties assignment needs its own bridge for tabs populated through item settings.
 *
 * Fabric's 1.19.3 migration notes cover the switch to the new item group API:
 * https://fabricmc.net/2022/11/24/1193.html
 */
public final class FabricItemGroupBuilder {

    private final ResourceLocation identifier;
    private Supplier<ItemStack> icon = () -> ItemStack.EMPTY;
    private BiConsumer<List<ItemStack>, CreativeModeTab> displayItems;

    private FabricItemGroupBuilder(ResourceLocation identifier) {
        this.identifier = Objects.requireNonNull(identifier, "identifier cannot be null");
    }

    public static FabricItemGroupBuilder create(ResourceLocation identifier) {
        return new FabricItemGroupBuilder(identifier);
    }

    public FabricItemGroupBuilder icon(Supplier<ItemStack> icon) {
        this.icon = Objects.requireNonNull(icon, "icon cannot be null");
        return this;
    }

    public FabricItemGroupBuilder stacksForDisplay(Consumer<List<ItemStack>> items) {
        return appendItems(items);
    }

    public FabricItemGroupBuilder appendItems(Consumer<List<ItemStack>> items) {
        return appendItems((stacks, tab) -> items.accept(stacks));
    }

    public FabricItemGroupBuilder appendItems(BiConsumer<List<ItemStack>, CreativeModeTab> items) {
        this.displayItems = items;
        return this;
    }

    public static CreativeModeTab build(ResourceLocation identifier, Supplier<ItemStack> icon) {
        return create(identifier).icon(icon).build();
    }

    public CreativeModeTab build() {
        CreativeModeTab.Builder builder = FabricItemGroup.builder(identifier).icon(() -> icon.get());
        CreativeModeTab[] tab = new CreativeModeTab[1];
        tab[0] = builder.displayItems((flags, output, permissions) -> {
            if (displayItems != null) {
                List<ItemStack> stacks = new ArrayList<>();
                displayItems.accept(stacks, tab[0]);
                output.acceptAll(stacks);
            }
        }).build();
        return tab[0];
    }
}
