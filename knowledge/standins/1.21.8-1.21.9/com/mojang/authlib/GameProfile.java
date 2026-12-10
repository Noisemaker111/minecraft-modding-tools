package mmt.standin.com.mojang.authlib;

import com.mojang.authlib.properties.PropertyMap;

/** Authlib's GameProfile exposes its property map through the record accessor in 1.21.9. */
public final class GameProfile {

    private GameProfile() {}

    public static PropertyMap getProperties(com.mojang.authlib.GameProfile self) {
        return self.properties();
    }
}
