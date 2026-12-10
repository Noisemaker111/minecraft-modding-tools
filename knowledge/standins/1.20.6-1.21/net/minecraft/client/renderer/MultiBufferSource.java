package mmt.standin.net.minecraft.client.renderer;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;

/**
 * 1.20.6 allotted one reusable BufferBuilder to each fixed render type and one shared builder.
 * 1.21's BufferSource creates the batch builders itself and accepts their ByteBufferBuilder storage.
 * Preserve the order of the old fixed map when supplying the backing storage.
 * NeoForge's 1.21 primer (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md,
 * CC BY 4.0) notes that "MultiBufferSource#immediateWithBuffers now takes in a SequencedMap".
 */
public final class MultiBufferSource {
    private MultiBufferSource() {}

    public static BufferSource immediate(BufferBuilder builder) {
        return net.minecraft.client.renderer.MultiBufferSource.immediate(builder.buffer);
    }

    public static BufferSource immediateWithBuffers(Map fixed, BufferBuilder fallback) {
        LinkedHashMap buffers = new LinkedHashMap();
        fixed.forEach((type, builder) -> buffers.put(type, ((BufferBuilder) builder).buffer));
        return net.minecraft.client.renderer.MultiBufferSource.immediateWithBuffers(buffers, fallback.buffer);
    }
}
