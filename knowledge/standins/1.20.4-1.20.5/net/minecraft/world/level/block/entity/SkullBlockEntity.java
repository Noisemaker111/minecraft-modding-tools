package mmt.standin.net.minecraft.world.level.block.entity;

import com.mojang.authlib.GameProfile;
import net.minecraft.world.item.component.ResolvableProfile;

/**
 * 1.20.4's SkullBlockEntity.getOwnerProfile() on 1.20.5.
 *
 * Read from both releases: 1.20.4's skull kept its owner as a GameProfile (null for none), filled in by the profile
 * cache once resolved, and getOwnerProfile() gave it. 1.20.5 keeps a ResolvableProfile (null for none), whose
 * gameProfile() is that profile, the resolved one once the skull has resolved it.
 *
 * NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0) does not list this method; it
 * agrees on the type: "`net.minecraft.client.renderer.blockentity.SkullBlockRenderer#getRenderType(SkullBlock$Type, GameProfile)` -> `getRenderType(SkullBlock$Type, ResolvableProfile)`".
 */
public final class SkullBlockEntity {

    private SkullBlockEntity() {}

    public static GameProfile getOwnerProfile(net.minecraft.world.level.block.entity.SkullBlockEntity self) {
        ResolvableProfile owner = self.getOwnerProfile();
        return owner == null ? null : owner.gameProfile();
    }
}
