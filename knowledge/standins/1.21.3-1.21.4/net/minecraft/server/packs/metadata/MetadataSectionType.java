package mmt.standin.net.minecraft.server.packs.metadata;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;

/**
 * 1.21.3's fromCodec made a named serializer and used JsonOps to encode its section. 1.21.4 retains
 * the same name and codec as record components, as described by NeoForge's 1.21.4 primer (CC BY 4.0).
 */
public final class MetadataSectionType {
    private MetadataSectionType() {}

    public static net.minecraft.server.packs.metadata.MetadataSectionType fromCodec(String name, Codec codec) {
        return new net.minecraft.server.packs.metadata.MetadataSectionType(name, codec);
    }

    public static JsonObject toJson(net.minecraft.server.packs.metadata.MetadataSectionType self, Object value) {
        return (JsonObject) self.codec().encodeStart(JsonOps.INSTANCE, value).getOrThrow();
    }
}
