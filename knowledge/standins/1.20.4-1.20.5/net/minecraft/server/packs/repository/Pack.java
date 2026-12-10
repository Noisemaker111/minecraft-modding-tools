package mmt.standin.net.minecraft.server.packs.repository;

import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;

/**
 * 1.20.4's pack factory on 1.20.5. The old factory read metadata, kept the ID, title, and source, and set a default
 * position without fixing it. In 1.20.5 those arguments moved to PackLocationInfo and PackSelectionConfig. The old
 * factory had no identity for 1.20.5's known-pack negotiation, so the pack still supplies its full data.
 */
public final class Pack {

    private Pack() {}

    public static net.minecraft.server.packs.repository.Pack readMetaAndCreate(String id, Component title, boolean required,
            net.minecraft.server.packs.repository.Pack.ResourcesSupplier supplier, PackType type,
            net.minecraft.server.packs.repository.Pack.Position position, PackSource source) {
        PackLocationInfo location = new PackLocationInfo(id, title, source, Optional.empty());
        PackSelectionConfig selection = new PackSelectionConfig(required, position, false);
        return net.minecraft.server.packs.repository.Pack.readMetaAndCreate(location, supplier, type, selection);
    }
}
