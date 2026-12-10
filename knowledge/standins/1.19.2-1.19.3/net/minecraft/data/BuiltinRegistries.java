package mmt.standin.net.minecraft.data;

import com.mojang.serialization.Lifecycle;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

/**
 * 1.19.2's vanilla worldgen registry root. 1.19.3 moved these entries into the
 * vanilla data pack and loads them through RegistryDataLoader. Use that same
 * loader so references between dynamic registries resolve within the snapshot.
 * This view covers vanilla data, independent of a world's selected data packs.
 */
public final class BuiltinRegistries {

    public static final RegistryAccess ACCESS = loadVanilla();
    public static final Registry REGISTRY = rootRegistry(ACCESS);
    public static final Registry BIOME = ACCESS.registryOrThrow(Registries.BIOME);
    public static final Registry DIMENSION_TYPE = ACCESS.registryOrThrow(Registries.DIMENSION_TYPE);
    public static final Registry CONFIGURED_CARVER = ACCESS.registryOrThrow(Registries.CONFIGURED_CARVER);
    public static final Registry CONFIGURED_FEATURE = ACCESS.registryOrThrow(Registries.CONFIGURED_FEATURE);
    public static final Registry PLACED_FEATURE = ACCESS.registryOrThrow(Registries.PLACED_FEATURE);
    public static final Registry STRUCTURES = ACCESS.registryOrThrow(Registries.STRUCTURE);

    private BuiltinRegistries() {}

    private static RegistryAccess loadVanilla() {
        RegistryAccess context = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        try (MultiPackResourceManager resources = new MultiPackResourceManager(
                PackType.SERVER_DATA, List.of(new ServerPacksSource().getVanillaPack()))) {
            return RegistryDataLoader.load(resources, context, RegistryDataLoader.WORLDGEN_REGISTRIES);
        }
    }

    private static Registry rootRegistry(RegistryAccess access) {
        MappedRegistry root = new MappedRegistry(
            ResourceKey.createRegistryKey(new ResourceLocation("root")), Lifecycle.experimental());
        Iterator entries = access.registries().iterator();
        while (entries.hasNext()) {
            RegistryAccess.RegistryEntry entry = (RegistryAccess.RegistryEntry) entries.next();
            root.register(entry.key(), entry.value(), entry.value().registryLifecycle());
        }
        return root.freeze();
    }

}
