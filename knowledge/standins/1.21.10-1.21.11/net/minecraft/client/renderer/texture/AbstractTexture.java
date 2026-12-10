package mmt.standin.net.minecraft.client.renderer.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;

/**
 * 1.21.10's AbstractTexture setters mutated its GpuTexture. In 1.21.11 it carries a separate, shared sampler. Swap the
 * sampler through SamplerCache, retaining its filter or address modes when the old setter would leave them alone.
 *
 * NeoForge's 1.21.11 primer documents the move to SamplerCache#getSampler:
 * https://github.com/neoforged/.github/blob/main/primers/1.21.11/index.md
 */
public final class AbstractTexture {

    private AbstractTexture() {}

    public static void setFilter(net.minecraft.client.renderer.texture.AbstractTexture self, boolean blur, boolean mipmaps) {
        GpuSampler current = sampler(self);
        FilterMode filter = blur ? FilterMode.LINEAR : FilterMode.NEAREST;
        self.sampler = RenderSystem.getSamplerCache().getSampler(
            current.getAddressModeU(), current.getAddressModeV(), filter, filter, mipmaps
        );
    }

    public static void setClamp(net.minecraft.client.renderer.texture.AbstractTexture self, boolean clamp) {
        GpuSampler current = sampler(self);
        AddressMode address = clamp ? AddressMode.CLAMP_TO_EDGE : AddressMode.REPEAT;
        self.sampler = RenderSystem.getSamplerCache().getSampler(
            address, address, current.getMinFilter(), current.getMagFilter(), current.getMaxLod().orElse(1.0) > 0.0
        );
    }

    public static void setUseMipmaps(net.minecraft.client.renderer.texture.AbstractTexture self, boolean mipmaps) {
        GpuSampler current = sampler(self);
        self.sampler = RenderSystem.getSamplerCache().getSampler(
            current.getAddressModeU(), current.getAddressModeV(), current.getMinFilter(), current.getMagFilter(), mipmaps
        );
    }

    private static GpuSampler sampler(net.minecraft.client.renderer.texture.AbstractTexture texture) {
        texture.getTexture();
        GpuSampler sampler = texture.getSampler();
        if (sampler != null) {
            return sampler;
        }
        return RenderSystem.getSamplerCache().getSampler(
            AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.NEAREST, FilterMode.LINEAR, false
        );
    }
}
