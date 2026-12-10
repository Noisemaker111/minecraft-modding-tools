package mmt.standin.net.minecraft.client.player;

import net.minecraft.resources.ResourceLocation;

/**
 * 1.20.1's player texture and model getters on 1.20.2. The old getters read PlayerInfo when
 * available and otherwise used the profile's default skin and model with no cape or elytra.
 * In 1.20.2 getSkin() makes that same choice and returns the four values in a PlayerSkin.
 * The model's id is still the old "slim" or "default" string.
 */
public final class AbstractClientPlayer {

    private AbstractClientPlayer() {}

    public static ResourceLocation getSkinTextureLocation(net.minecraft.client.player.AbstractClientPlayer self) {
        return self.getSkin().texture();
    }

    public static ResourceLocation getCloakTextureLocation(net.minecraft.client.player.AbstractClientPlayer self) {
        return self.getSkin().capeTexture();
    }

    public static ResourceLocation getElytraTextureLocation(net.minecraft.client.player.AbstractClientPlayer self) {
        return self.getSkin().elytraTexture();
    }

    public static String getModelName(net.minecraft.client.player.AbstractClientPlayer self) {
        return self.getSkin().model().id();
    }
}
