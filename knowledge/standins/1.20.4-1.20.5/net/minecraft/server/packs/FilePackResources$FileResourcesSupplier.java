package mmt.standin.net.minecraft.server.packs;

import java.io.File;
import java.nio.file.Path;
import net.minecraft.server.packs.FilePackResources;

/**
 * Both releases open the same zip and overlays. 1.20.4 carried a built-in flag on the supplier itself. The 1.20.5
 * supplier gets the pack's source and known-pack identity in the location passed when the pack opens.
 */
public final class FilePackResources$FileResourcesSupplier {

    private FilePackResources$FileResourcesSupplier() {}

    public static FilePackResources.FileResourcesSupplier init(File file, boolean builtin) {
        return new FilePackResources.FileResourcesSupplier(file);
    }

    public static FilePackResources.FileResourcesSupplier init(Path path, boolean builtin) {
        return new FilePackResources.FileResourcesSupplier(path);
    }
}
