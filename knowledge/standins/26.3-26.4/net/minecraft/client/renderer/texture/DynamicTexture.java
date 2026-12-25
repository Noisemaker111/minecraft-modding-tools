package mmt.standin.net.minecraft.client.renderer.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.function.Supplier;

/** 26.3's DynamicTexture on 26.4: a texture made from an image the mod keeps and uploads again after changing it. */
public class DynamicTexture extends AbstractTexture {

    private NativeImage pixels;
    private final Supplier<String> label;

    public DynamicTexture(Supplier<String> label, NativeImage pixels) {
        this.pixels = pixels;
        this.label = label;
        create();
        upload();
    }

    public DynamicTexture(String label, int width, int height, boolean zeroed) {
        this.pixels = new NativeImage(width, height, zeroed);
        this.label = () -> label;
        create();
    }

    public DynamicTexture(Supplier<String> label, int width, int height, boolean zeroed) {
        this.pixels = new NativeImage(width, height, zeroed);
        this.label = label;
        create();
    }

    void create() {
        texture = RenderSystem.getDevice().createTexture(label, 5, GpuFormat.RGBA8_UNORM, pixels.getWidth(), pixels.getHeight(), 1, 1);
        sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
        textureView = RenderSystem.getDevice().createTextureView(texture);
    }

    public void upload() {
        if (pixels != null && texture != null) {
            pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture);
        }
    }

    public NativeImage getPixels() {
        return pixels;
    }

    public void setPixels(NativeImage image) {
        if (pixels != null) {
            pixels.close();
        }
        pixels = image;
    }

    @Override
    public void close() {
        if (pixels != null) {
            pixels.close();
            pixels = null;
        }
        super.close();
    }
}
