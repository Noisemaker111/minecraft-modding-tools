package mmt.standin.net.minecraft.client.renderer;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexSorting;

/**
 * In 1.20.6 RenderType.end checked for an open batch, optionally sorted its quads, and drew it
 * under this type's render state. The 1.21 BufferSource similarly builds, sorts and calls draw.
 * NeoForge's 1.21 primer (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md,
 * CC BY 4.0) says "RenderType#end is now RenderType#draw and takes a MeshData."
 */
public final class RenderType {
    private RenderType() {}

    public static void end(net.minecraft.client.renderer.RenderType self, BufferBuilder builder, VertexSorting sorting) {
        if (!mmt.standin.com.mojang.blaze3d.vertex.BufferBuilder.building(builder)) {
            return;
        }
        MeshData mesh = builder.build();
        if (mesh != null) {
            if (self.sortOnUpload()) {
                mesh.sortQuads(builder.buffer, sorting);
            }
            self.draw(mesh);
        }
    }
}
