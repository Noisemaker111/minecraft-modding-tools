package mmt.standin.net.minecraft.client.renderer.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.io.IOException;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** 26.3's ReloadableTexture on 26.4: a texture read from the resource packs, read again when they reload. */
public abstract class ReloadableTexture extends AbstractTexture {

    private final Identifier resourceId;

    public ReloadableTexture(Identifier resourceId) {
        this.resourceId = resourceId;
    }

    public Identifier resourceId() {
        return resourceId;
    }

    public void apply(TextureContents contents) {
        try (NativeImage image = contents.image()) {
            setSampler(contents);
            doLoad(image);
        }
    }

    protected void setSampler(TextureContents contents) {
        AddressMode address = contents.clamp() ? AddressMode.CLAMP_TO_EDGE : AddressMode.REPEAT;
        FilterMode filter = contents.blur() ? FilterMode.LINEAR : FilterMode.NEAREST;
        sampler = RenderSystem.getSamplerCache().getSampler(address, address, filter, filter, false);
    }

    protected void doLoad(NativeImage image) {
        close();
        texture = RenderSystem.getDevice().createTexture(resourceId.toString(), 5, GpuFormat.RGBA8_UNORM, image.getWidth(), image.getHeight(), 1, 1);
        textureView = RenderSystem.getDevice().createTextureView(texture);
        image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture);
    }

    public abstract TextureContents loadContents(ResourceManager resources) throws IOException;
}
