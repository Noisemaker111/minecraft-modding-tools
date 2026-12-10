package mmt.standin.net.minecraft.server.packs;

import java.io.IOException;
import mmt.standin.net.minecraft.server.packs.metadata.MetadataSectionSerializer;

/**
 * 1.21.3 asks a pack for a named section using its serializer. 1.21.4 performs the same lookup
 * with the MetadataSectionType name and codec, as described by the NeoForge 1.21.4 primer (CC BY 4.0).
 */
public final class PackResources {
    private PackResources() {}

    public static Object getMetadataSection(net.minecraft.server.packs.PackResources self,
            MetadataSectionSerializer serializer) throws IOException {
        return self.getMetadataSection(serializer.asType());
    }
}
