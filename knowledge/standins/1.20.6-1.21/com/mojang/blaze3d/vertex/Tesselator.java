package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 1.20.6's Tesselator kept a reusable builder and drew its finished batch with BufferUploader.
 * 1.21 keeps the backing ByteBufferBuilder and makes a fresh BufferBuilder for each begin.
 * NeoForge's 1.21 primer (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md,
 * CC BY 4.0) describes the split: "The MeshData provided ... can be built via BufferBuilder#buildOrThrow.
 * This replaces BufferBuilder#end."
 */
public final class Tesselator {
    private static final Map<com.mojang.blaze3d.vertex.Tesselator, com.mojang.blaze3d.vertex.BufferBuilder> BUILDERS = new WeakHashMap<>();

    private Tesselator() {}

    public static synchronized com.mojang.blaze3d.vertex.BufferBuilder getBuilder(com.mojang.blaze3d.vertex.Tesselator self) {
        return BUILDERS.computeIfAbsent(self, tesselator -> BufferBuilder.reuse(tesselator.buffer));
    }

    public static void end(com.mojang.blaze3d.vertex.Tesselator self) {
        MeshData mesh = getBuilder(self).build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }
}
