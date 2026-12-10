package mmt.standin.net.minecraft.server.packs.metadata;

import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.server.packs.metadata.MetadataSectionType;

/**
 * 1.21.3 metadata serializers supplied a section name and a JSON reader. 1.21.4 looks up the same
 * named JSON section and hands it to a codec. NeoForge's 1.21.4 primer (CC BY 4.0) says the serializers
 * "have been replaced by its MetadataSectionType instead, which holds the name of the section and the codec".
 */
public interface MetadataSectionSerializer {
    String getMetadataSectionName();

    Object fromJson(JsonObject json);

    default MetadataSectionType asType() {
        return new MetadataSectionType(getMetadataSectionName(), new SectionCodec(this));
    }

    static MetadataSectionSerializer from(MetadataSectionType type) {
        if (type.codec() instanceof SectionCodec adapter) {
            return adapter.serializer();
        }
        return new CodecSerializer(type);
    }

    record CodecSerializer(MetadataSectionType type) implements MetadataSectionSerializer {
        @Override
        public String getMetadataSectionName() {
            return type.name();
        }

        @Override
        public Object fromJson(JsonObject json) {
            return type.codec().parse(JsonOps.INSTANCE, json).getOrThrow();
        }

        @Override
        public MetadataSectionType asType() {
            return type;
        }
    }

    // Record equality preserves the old serializer's identity as a BuiltInMetadata key.
    record SectionCodec(MetadataSectionSerializer serializer) implements Codec {
        @Override
        public DataResult decode(DynamicOps ops, Object input) {
            JsonObject json = (JsonObject) ops.convertTo(JsonOps.INSTANCE, input);
            return DataResult.success(Pair.of(serializer.fromJson(json), ops.empty()));
        }

        @Override
        public DataResult encode(Object value, DynamicOps ops, Object prefix) {
            return DataResult.error(() -> "Metadata section " + serializer.getMetadataSectionName() + " is read-only");
        }
    }
}
