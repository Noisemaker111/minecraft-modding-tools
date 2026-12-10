package mmt.standin.net.minecraft.client.resources;

import net.minecraft.core.ClientAsset;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * In 1.21.8 PlayerSkin stored each registered texture path and the optional body texture URL.
 * In 1.21.9 it stores each as a ClientAsset.Texture. SkinTextureDownloader constructs a DownloadedTexture
 * with the registered path and URL. ResourceTexture holds the paths for locally registered textures.
 *
 * NeoForge's 1.21.9 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.9/index.md)
 * describes the move to ClientAsset.Texture and the texture, cape and elytra accessor changes.
 */
public final class PlayerSkin {

    private PlayerSkin() {}

    public static net.minecraft.world.entity.player.PlayerSkin init(ResourceLocation texture, String textureUrl,
            ResourceLocation cape, ResourceLocation elytra, PlayerModelType model, boolean secure) {
        ClientAsset.Texture body = textureUrl == null ? resourceTexture(texture) : new ClientAsset.DownloadedTexture(texture, textureUrl);
        return new net.minecraft.world.entity.player.PlayerSkin(body, resourceTexture(cape), resourceTexture(elytra), model, secure);
    }

    public static ResourceLocation texture(net.minecraft.world.entity.player.PlayerSkin self) {
        return texturePath(self.body());
    }

    public static String textureUrl(net.minecraft.world.entity.player.PlayerSkin self) {
        return self.body() instanceof ClientAsset.DownloadedTexture downloaded ? downloaded.url() : null;
    }

    public static ResourceLocation capeTexture(net.minecraft.world.entity.player.PlayerSkin self) {
        return texturePath(self.cape());
    }

    public static ResourceLocation elytraTexture(net.minecraft.world.entity.player.PlayerSkin self) {
        return texturePath(self.elytra());
    }

    private static ClientAsset.Texture resourceTexture(ResourceLocation path) {
        return path == null ? null : new ClientAsset.ResourceTexture(path, path);
    }

    private static ResourceLocation texturePath(ClientAsset.Texture texture) {
        return texture == null ? null : texture.texturePath();
    }
}
