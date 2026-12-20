import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;

// Exercise both the defaulted and ordinary registry paths with real JSON.
public class RegistryNameCalls {
    static <T> int probe(Registry<T> registry, String path) {
        var ops = JsonOps.INSTANCE;
        var expected = ResourceLocation.parse(path);
        var value = registry.get(expected);
        var ref = registry.getHolder(expected).orElseThrow();
        Codec<T> values = registry.byNameCodec();
        Codec<Holder<T>> refs = registry.holderByNameCodec();
        if (value == null || ref.value() != value) return -1;
        var result = values.encodeStart(ops, value);
        if (result.lifecycle() != Lifecycle.experimental()) return -25;
        var encoded = result.getOrThrow();
        if (!encoded.getAsString().equals("minecraft:" + path)) return -2;
        if (values.parse(ops, encoded).getOrThrow() != value) return -3;
        if (values.parse(ops, encoded).lifecycle() != Lifecycle.stable()) return -26;
        if (refs.parse(ops, ops.createString(path)).getOrThrow() != ref) return -4;
        if (!refs.encodeStart(ops, ref).getOrThrow().getAsString().equals(encoded.getAsString())) return -5;
        var unknown = values.parse(ops, ops.createString("example:absent"));
        if (unknown.result().isPresent() || !unknown.error().orElseThrow().message().endsWith("]: example:absent")) return -6;
        var invalid = refs.parse(ops, ops.createString("BAD key"));
        if (invalid.result().isPresent() || !invalid.error().orElseThrow().message().equals(
                "Not a valid resource location: BAD key Non [a-z0-9/._-] character in path of location: minecraft:BAD key")) return -7;
        if (values.parse(ops, ops.emptyMap()).result().isPresent()) return -8;
        if (registry.getHolder(expected).orElseThrow() != ref) return -9;
        return 1;
    }

    @SuppressWarnings({"rawtypes","unchecked"})
    public static int test() {
        Registry blocks = BuiltInRegistries.BLOCK;
        Registry sounds = BuiltInRegistries.SOUND_EVENT;
        int a = probe(blocks, "wheat");
        if (a != 1) return a;
        int b = probe(sounds, "entity.item.pickup");
        if (b != 1) return b - 10;
        var id = ResourceLocation.parse("wheat");
        var ops = JsonOps.INSTANCE;
        if (sounds.byNameCodec().encodeStart(ops, blocks.get(id)).result().isPresent()) return -21;
        // Stock accepts a reference from a different registry on encode.
        // The destination still cannot decode that key.
        var foreign = blocks.getHolder(id).orElseThrow();
        var json = sounds.holderByNameCodec().encodeStart(ops, foreign).result();
        if (json.isEmpty()) return -22;
        if (sounds.holderByNameCodec().parse(ops, json.get()).result().isPresent()) return -23;
        return a + b;
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        System.out.println("registry-name-calls=" + test());
    }
}
