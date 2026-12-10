package mmt.standin.net.minecraft.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

/** A legacy UV-addressed sheet assembled from 1.20.2 GUI sprites on each resource reload. */
public final class LegacyGuiTexture extends SimpleTexture {
    public record Sprite(String path, int x, int y, int width, int height, int sourceWidth, int border, boolean overlay) {
        public Sprite(String path, int x, int y, int width, int height) {
            this(path, x, y, width, height, width, 0, false);
        }

        public static Sprite sliced(String path, int x, int y, int width, int height, int sourceWidth, int border) {
            return new Sprite(path, x, y, width, height, sourceWidth, border, false);
        }

        public static Sprite overlay(String path, int x, int y, int width, int height) {
            return new Sprite(path, x, y, width, height, width, 0, true);
        }
    }

    private final int size;
    private final Sprite[] sprites;

    public LegacyGuiTexture(String path, int size, Sprite... sprites) {
        super(new ResourceLocation("textures/gui/" + path + ".png"));
        this.size = size;
        this.sprites = sprites;
    }

    public ResourceLocation location() {
        if (RenderSystem.isOnRenderThreadOrInit()) {
            register();
        } else {
            RenderSystem.recordRenderCall(this::register);
        }
        return location;
    }

    private void register() {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        if (textures.getTexture(location, null) == null) {
            textures.register(location, this);
        }
    }

    @Override
    public TextureImage getTextureImage(ResourceManager resources) {
        if (resources.getResource(location).isPresent()) {
            return super.getTextureImage(resources);
        }
        List<NativeImage> sources = new ArrayList<>();
        try {
            int scale = 1;
            for (Sprite sprite : sprites) {
                try (var stream = resources.open(new ResourceLocation("textures/gui/sprites/" + sprite.path() + ".png"))) {
                    NativeImage image = NativeImage.read(stream);
                    sources.add(image);
                    scale = Math.max(scale, Mth.positiveCeilDiv(image.getWidth(), sprite.sourceWidth()));
                    scale = Math.max(scale, Mth.positiveCeilDiv(image.getHeight(), sprite.height()));
                }
            }
            NativeImage atlas = new NativeImage(size * scale, size * scale, true);
            try {
                for (int i = 0; i < sprites.length; i++) {
                    copy(sources.get(i), atlas, sprites[i], scale);
                }
                return new TextureImage(null, atlas);
            } catch (RuntimeException e) {
                atlas.close();
                throw e;
            }
        } catch (IOException e) {
            return new TextureImage(e);
        } finally {
            sources.forEach(NativeImage::close);
        }
    }

    private static void copy(NativeImage source, NativeImage atlas, Sprite sprite, int scale) {
        int width = sprite.sourceWidth() * scale;
        int height = sprite.height() * scale;
        if (source.getWidth() == width && source.getHeight() == height) {
            place(source, atlas, sprite, scale);
            return;
        }
        try (NativeImage resized = new NativeImage(width, height, false)) {
            source.resizeSubRectTo(0, 0, source.getWidth(), source.getHeight(), resized);
            place(resized, atlas, sprite, scale);
        }
    }

    private static void place(NativeImage source, NativeImage atlas, Sprite sprite, int scale) {
        int width = sprite.width() * scale;
        int height = sprite.height() * scale;
        int x = sprite.x() * scale;
        int y = sprite.y() * scale;
        if (sprite.overlay()) {
            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    atlas.blendPixel(x + column, y + row, source.getPixelRGBA(column, row));
                }
            }
        } else if (sprite.border() != 0) {
            int border = sprite.border() * scale;
            int sourceWidth = source.getWidth();
            source.copyRect(atlas, 0, 0, x, y, border, height, false, false);
            int middle = (sourceWidth - width) / 2;
            source.copyRect(atlas, middle + border, 0, x + border, y, width - 2 * border, height, false, false);
            source.copyRect(atlas, sourceWidth - border, 0, x + width - border, y, border, height, false, false);
        } else {
            source.copyRect(atlas, 0, 0, x, y, width, height, false, false);
        }
    }
}
