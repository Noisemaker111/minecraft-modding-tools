package mmt.standin.net.minecraft.server.packs.repository;

import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.PackResources;

/**
 * In 26.2 openPrimary returned the resource view without overlays. In 26.3 the file,
 * path, vanilla, and NeoForge jar suppliers still open that same view in openMetadata.
 * Its declared return type now also permits metadata-only implementations, which
 * have no primary resource view.
 *
 * The NeoForge 26.3 primer lists openPrimary as renamed to openMetadata.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class Pack$ResourcesSupplier {

    private Pack$ResourcesSupplier() {}

    public static PackResources openPrimary(
            net.minecraft.server.packs.repository.Pack.ResourcesSupplier self, PackLocationInfo location) {
        PackMetadataResources metadata = self.openMetadata(location);
        if (metadata instanceof PackResources resources) {
            return resources;
        }
        metadata.close();
        throw new UnsupportedOperationException("Pack supplier exposes metadata only: " + location.id());
    }
}
