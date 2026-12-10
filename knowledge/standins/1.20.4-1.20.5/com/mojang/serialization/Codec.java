package mmt.standin.com.mojang.serialization;

import com.mojang.serialization.MapCodec;

/**
 * DFU 6.0.8's Codec.optionalField(name, codec) on DFU 7.0.14.
 * The old overload built an OptionalFieldCodec that treated both a missing field and a failed decode as empty.
 * DFU 7 adds a lenient parameter to that factory. Its lenient path preserves the old behavior on partial errors too.
 */
public final class Codec {

    private Codec() {}

    public static MapCodec optionalField(String name, com.mojang.serialization.Codec elementCodec) {
        return com.mojang.serialization.Codec.optionalField(name, elementCodec, true);
    }
}
