package mmt.standin.net.minecraft.server.packs;

import mmt.standin.net.minecraft.server.packs.metadata.MetadataSectionSerializer;

/**
 * Both releases store already decoded sections as a map. 1.21.4 uses the metadata type as the map key,
 * as part of the move to named codecs described in NeoForge's 1.21.4 primer (CC BY 4.0).
 */
public final class BuiltInMetadata {
    private BuiltInMetadata() {}

    public static Object get(net.minecraft.server.packs.BuiltInMetadata self, MetadataSectionSerializer serializer) {
        return self.get(serializer.asType());
    }

    public static net.minecraft.server.packs.BuiltInMetadata of(MetadataSectionSerializer serializer, Object value) {
        return net.minecraft.server.packs.BuiltInMetadata.of(serializer.asType(), value);
    }

    public static net.minecraft.server.packs.BuiltInMetadata of(MetadataSectionSerializer first, Object firstValue,
            MetadataSectionSerializer second, Object secondValue) {
        return net.minecraft.server.packs.BuiltInMetadata.of(first.asType(), firstValue, second.asType(), secondValue);
    }
}
