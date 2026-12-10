package mmt.standin.net.minecraft.client.resources;

import com.mojang.authlib.GameProfile;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * 1.21.8's SkinManager returned the result of the skin lookup if its future had completed,
 * falling back to the caller's default or DefaultPlayerSkin. 1.21.9's SkinManager.get still
 * returns the cached future of an Optional skin, and createLookup(profile, false) makes
 * a supplier that also accepts unsigned skins, as lookupInsecure did.
 */
public final class SkinManager {

    private SkinManager() {}

    public static PlayerSkin getInsecureSkin(net.minecraft.client.resources.SkinManager self, GameProfile profile) {
        PlayerSkin skin = getInsecureSkin(self, profile, null);
        return skin == null ? DefaultPlayerSkin.get(profile) : skin;
    }

    public static PlayerSkin getInsecureSkin(net.minecraft.client.resources.SkinManager self, GameProfile profile, PlayerSkin fallback) {
        Optional result = (Optional) self.get(profile).getNow(Optional.empty());
        return (PlayerSkin) result.orElse(fallback);
    }

    public static Supplier lookupInsecure(net.minecraft.client.resources.SkinManager self, GameProfile profile) {
        return self.createLookup(profile, false);
    }
}
