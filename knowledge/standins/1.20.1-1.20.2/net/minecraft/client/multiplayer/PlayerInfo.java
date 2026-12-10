package mmt.standin.net.minecraft.client.multiplayer;

import net.minecraft.resources.ResourceLocation;

/**
 * 1.20.1's PlayerInfo texture and model getters on 1.20.2. The old getters requested the
 * profile textures and fell back to the default skin and model until they were available.
 * In 1.20.2 getSkin() does that through the profile's skin lookup and returns a PlayerSkin.
 * Cape and elytra textures still remain null when absent.
 */
public final class PlayerInfo {

    private PlayerInfo() {}

    public static ResourceLocation getSkinLocation(net.minecraft.client.multiplayer.PlayerInfo self) {
        return self.getSkin().texture();
    }

    public static ResourceLocation getCapeLocation(net.minecraft.client.multiplayer.PlayerInfo self) {
        return self.getSkin().capeTexture();
    }

    public static ResourceLocation getElytraLocation(net.minecraft.client.multiplayer.PlayerInfo self) {
        return self.getSkin().elytraTexture();
    }

    public static String getModelName(net.minecraft.client.multiplayer.PlayerInfo self) {
        return self.getSkin().model().id();
    }
}
