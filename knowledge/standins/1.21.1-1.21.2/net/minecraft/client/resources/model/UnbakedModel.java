package mmt.standin.net.minecraft.client.resources.model;

import java.util.function.Function;

/**
 * 1.21.1's UnbakedModel.resolveParents(Function) on 1.21.2.
 *
 * Read from both releases: 1.21.1's UnbakedModel.resolveParents(Function<ResourceLocation, UnbakedModel>) resolved
 * referenced parent/dependency models. 1.21.2 replaced it with resolveDependencies(UnbakedModel.Resolver), whose single
 * abstract method resolve(ResourceLocation) returns UnbakedModel.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): UnbakedModel#resolveParents -> UnbakedModel#resolveDependencies(Resolver).
 */
public final class UnbakedModel {

    private UnbakedModel() {}

    public static void resolveParents(net.minecraft.client.resources.model.UnbakedModel self, Function modelGetter) {
        self.resolveDependencies(id -> (net.minecraft.client.resources.model.UnbakedModel) modelGetter.apply(id));
    }
}
