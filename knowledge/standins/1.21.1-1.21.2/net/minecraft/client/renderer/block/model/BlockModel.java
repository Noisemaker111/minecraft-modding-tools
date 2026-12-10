package mmt.standin.net.minecraft.client.renderer.block.model;

import java.util.function.Function;
import net.minecraft.client.resources.model.UnbakedModel;

/**
 * 1.21.1's BlockModel.resolveParents(Function) on 1.21.2.
 *
 * Read from both releases: 1.21.1's BlockModel implemented UnbakedModel.resolveParents(Function). 1.21.2 renamed this
 * to resolveDependencies(UnbakedModel.Resolver).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): UnbakedModel/BlockModel#resolveParents -> #resolveDependencies(Resolver).
 */
public final class BlockModel {

    private BlockModel() {}

    public static void resolveParents(net.minecraft.client.renderer.block.model.BlockModel self, Function modelGetter) {
        self.resolveDependencies(id -> (UnbakedModel) modelGetter.apply(id));
    }
}
