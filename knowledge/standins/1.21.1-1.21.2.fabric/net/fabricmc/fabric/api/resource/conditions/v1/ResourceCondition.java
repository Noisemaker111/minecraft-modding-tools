package mmt.standin.net.fabricmc.fabric.api.resource.conditions.v1;

import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;

/**
 * Fabric API's 1.21.1 ResourceCondition.test(HolderLookup.Provider) on 1.21.2.
 *
 * Fabric API 0.116.19+1.21.1 takes a nullable provider; 0.106.1+1.21.2 takes a nullable
 * RegistryOps.RegistryInfoLookup. In both game jars RegistryOps.HolderLookupAdapter looks up
 * the registry in the provider and maps it with RegistryInfo.fromRegistryLookup, preserving
 * the registry's holder owner, getter and elements lifecycle.
 */
public final class ResourceCondition {

    private ResourceCondition() {}

    public static boolean test(net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition self, HolderLookup.Provider provider) {
        RegistryOps.RegistryInfoLookup lookup = provider == null ? null : key ->
            provider.lookup(key).map(registry -> RegistryOps.RegistryInfo.fromRegistryLookup((HolderLookup.RegistryLookup) registry));
        return self.test(lookup);
    }
}
