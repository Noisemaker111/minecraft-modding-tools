package mmt.standin.net.minecraft.server.packs.repository;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.OverlayedPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.IoSupplier;

/**
 * 26.2's Pack.open returned one PackResources, with built-in overlays already combined by the supplier.
 * 26.3's Pack.open streams resources in pack-stack order, with the primary resource first. The NeoForge
 * 26.3 primer describes openFull becoming openResources and returning "a stream of PackResources".
 * Built-in suppliers still combine overlays, while the aggregate handles suppliers with multiple entries.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class Pack {

    private Pack() {}

    public static PackResources open(net.minecraft.server.packs.repository.Pack self) {
        try (Stream resources = self.open()) {
            List stack = resources.toList();
            if (stack.isEmpty()) {
                return new MetadataOnly(self.openMetadata());
            }
            PackResources primary = (PackResources) stack.getFirst();
            return stack.size() == 1 ? primary : new OverlayedPackResources(primary, stack.subList(1, stack.size()));
        }
    }

    private record MetadataOnly(PackMetadataResources metadata) implements PackResources {

        @Override
        public PackLocationInfo location() {
            return metadata.location();
        }

        @Override
        public IoSupplier getRootResource(String... path) {
            return metadata.getRootResource(path);
        }

        @Override
        public Object getMetadataSection(MetadataSectionType type) {
            return metadata.getMetadataSection(type);
        }

        @Override
        public IoSupplier getResource(PackType type, Identifier id) {
            return null;
        }

        @Override
        public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
        }

        @Override
        public Set getNamespaces(PackType type) {
            return Set.of();
        }

        @Override
        public void close() {
            metadata.close();
        }
    }
}
