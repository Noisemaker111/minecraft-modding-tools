package mmt.standin.net.minecraft.server.packs;

import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.repository.PackSource;

/** 1.20.4's directory pack kept an ID and built-in flag. 1.20.5 stores the ID and source in PackLocationInfo. */
public final class PathPackResources {

    private PathPackResources() {}

    public static net.minecraft.server.packs.PathPackResources init(String id, Path path, boolean builtin) {
        PackSource source = builtin ? PackSource.BUILT_IN : PackSource.DEFAULT;
        PackLocationInfo location = new PackLocationInfo(id, Component.literal(id), source, Optional.empty());
        return new net.minecraft.server.packs.PathPackResources(location, path);
    }
}
