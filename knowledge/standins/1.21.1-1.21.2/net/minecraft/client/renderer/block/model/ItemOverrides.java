package mmt.standin.net.minecraft.client.renderer.block.model;

import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedOverrides;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 1.21.1's ItemOverrides on 1.21.2, backed by BakedOverrides.
 *
 * Read from both releases: 1.21.1's ItemOverrides held baked item model overrides, exposed EMPTY, and resolved via
 * resolve(BakedModel, ItemStack, ClientLevel, LivingEntity, int) (returning the base model when no override matched).
 * 1.21.2 replaced ItemOverrides with BakedOverrides (BakedOverrides.EMPTY, findOverride(ItemStack, ClientLevel,
 * LivingEntity, int) returning null when no override matched). Wrapping BakedOverrides preserves both direct calls and
 * mod subclasses extending ItemOverrides.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ItemOverrides was replaced by BakedOverrides.
 */
public class ItemOverrides {

    public static final ItemOverrides EMPTY = new ItemOverrides(BakedOverrides.EMPTY);

    private final BakedOverrides delegate;

    protected ItemOverrides() {
        this.delegate = BakedOverrides.EMPTY;
    }

    private ItemOverrides(BakedOverrides delegate) {
        this.delegate = delegate == null ? BakedOverrides.EMPTY : delegate;
    }

    public ItemOverrides(ModelBaker baker, BlockModel model, List overrides) {
        this.delegate = new BakedOverrides(baker, overrides);
    }

    public BakedModel resolve(BakedModel model, ItemStack stack, ClientLevel level, LivingEntity entity, int seed) {
        BakedModel override = this.delegate.findOverride(stack, level, entity, seed);
        return override != null ? override : model;
    }

    public static ItemOverrides from(BakedOverrides baked) {
        return baked == null || baked == BakedOverrides.EMPTY ? EMPTY : new ItemOverrides(baked);
    }
}
