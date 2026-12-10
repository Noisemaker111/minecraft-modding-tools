package mmt.standin.com.mojang.blaze3d.systems;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * 1.21.5's texture attachments and buffer writes on 1.21.6.
 *
 * Both GlCommandEncoders bind the framebuffer and clear its attachments during createRenderPass, before returning the
 * pass. The new encoder receives views and uses them to select the underlying textures. The framebuffer is owned by
 * the texture, and the pass retains no views, so the views are scoped to setup while callers still own their textures.
 * presentTexture likewise consumes the view during the call. Old writeToBuffer copied source.remaining() bytes at the
 * requested offset; the new overload needs that range as a GpuBufferSlice. Texture uploads now take a layer after
 * the mip level. The old 2D texture occupies layer zero.
 *
 * See NeoForge's 1.21.6 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.6/index.md, CC BY 4.0)
 * for the new texture-view and buffer-slice parameters.
 */
public final class CommandEncoder {

    private CommandEncoder() {}

    public static RenderPass createRenderPass(com.mojang.blaze3d.systems.CommandEncoder self, GpuTexture color, OptionalInt clearColor) {
        return createRenderPass(self, color, clearColor, null, OptionalDouble.empty());
    }

    public static RenderPass createRenderPass(com.mojang.blaze3d.systems.CommandEncoder self, GpuTexture color, OptionalInt clearColor, GpuTexture depth, OptionalDouble clearDepth) {
        GpuDevice device = RenderSystem.getDevice();
        try (GpuTextureView colorView = device.createTextureView(color);
             GpuTextureView depthView = depth == null ? null : device.createTextureView(depth)) {
            return self.createRenderPass(() -> color.getLabel(), colorView, clearColor, depthView, clearDepth);
        }
    }

    public static void presentTexture(com.mojang.blaze3d.systems.CommandEncoder self, GpuTexture texture) {
        try (GpuTextureView view = RenderSystem.getDevice().createTextureView(texture)) {
            self.presentTexture(view);
        }
    }

    public static void writeToBuffer(com.mojang.blaze3d.systems.CommandEncoder self, GpuBuffer buffer, ByteBuffer source, int offset) {
        self.writeToBuffer(buffer.slice(offset, source.remaining()), source);
    }

    public static void writeToTexture(com.mojang.blaze3d.systems.CommandEncoder self, GpuTexture texture, NativeImage image, int mipLevel, int x, int y, int width, int height, int sourceX, int sourceY) {
        self.writeToTexture(texture, image, mipLevel, 0, x, y, width, height, sourceX, sourceY);
    }
}
