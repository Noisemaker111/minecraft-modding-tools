package mmt.standin.com.mojang.blaze3d.textures;

import com.mojang.blaze3d.GpuFormat;

/**
 * 26.1.2's TextureFormat enumerated four uncompressed pixel formats; 26.2's GpuFormat spells out their
 * channels and storage. Pixel size is the bytes in one block for those formats, which each store one pixel.
 * The 26.2 NeoForge primer (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md, CC BY 4.0)
 * lists "RED8 -> R8_UNORM", "RED8I -> R8_SINT", "RGBA8 -> RGBA8_UNORM", and "DEPTH32 -> D32_FLOAT".
 */
public final class TextureFormat {

    private TextureFormat() {}

    public static GpuFormat RED8() {
        return GpuFormat.R8_UNORM;
    }

    public static GpuFormat RED8I() {
        return GpuFormat.R8_SINT;
    }

    public static int pixelSize(GpuFormat self) {
        return self.blockSize();
    }
}
