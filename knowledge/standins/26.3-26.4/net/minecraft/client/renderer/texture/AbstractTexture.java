package mmt.standin.net.minecraft.client.renderer.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.TextureHandle;

/**
 * 26.3's AbstractTexture on 26.4.
 *
 * Read from both releases: 26.3's texture object holds a GPU texture, its view and a sampler, and the texture manager
 * keeps the object itself. 26.4's manager keeps providers that hand out a TextureHandle, which is a view and a sampler,
 * so the object is that handle and TextureManager's stand-in provides it.
 */
public abstract class AbstractTexture implements TextureHandle, AutoCloseable {

    protected GpuTexture texture;
    protected GpuTextureView textureView;
    protected GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.NEAREST, FilterMode.LINEAR, false);

    @Override
    public void close() {
        releaseTextures();
    }

    protected void releaseTextures() {
        if (texture != null) {
            texture.close();
            texture = null;
        }
        if (textureView != null) {
            textureView.close();
            textureView = null;
        }
    }

    public GpuTexture getTexture() {
        if (texture == null) {
            throw new IllegalStateException("Texture does not exist, can't get it before something initializes it");
        }
        return texture;
    }

    public GpuTextureView getTextureView() {
        if (textureView == null) {
            throw new IllegalStateException("Texture view does not exist, can't get it before something initializes it");
        }
        return textureView;
    }

    public GpuSampler getSampler() {
        return sampler;
    }

    @Override
    public GpuTextureView textureView() {
        return getTextureView();
    }

    @Override
    public GpuSampler sampler() {
        return getSampler();
    }
}
