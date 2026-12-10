package mmt.standin.net.minecraft.world.item.component;

import com.mojang.authlib.GameProfile;

/** The immediately available GameProfile in 1.21.8 is the partialProfile in 1.21.9. */
public final class ResolvableProfile {

    private ResolvableProfile() {}

    public static GameProfile gameProfile(net.minecraft.world.item.component.ResolvableProfile self) {
        return self.partialProfile();
    }
}
