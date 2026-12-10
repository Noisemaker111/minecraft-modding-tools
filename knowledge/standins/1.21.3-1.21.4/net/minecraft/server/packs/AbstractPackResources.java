package mmt.standin.net.minecraft.server.packs;

import java.io.InputStream;
import mmt.standin.net.minecraft.server.packs.metadata.MetadataSectionSerializer;

/**
 * Both releases read the named section from a pack metadata stream. 1.21.4 takes the name and codec
 * from a MetadataSectionType, the replacement described in NeoForge's 1.21.4 primer (CC BY 4.0).
 */
public final class AbstractPackResources {
    private AbstractPackResources() {}

    public static Object getMetadataFromStream(MetadataSectionSerializer serializer, InputStream input) {
        return net.minecraft.server.packs.AbstractPackResources.getMetadataFromStream(serializer.asType(), input);
    }
}
