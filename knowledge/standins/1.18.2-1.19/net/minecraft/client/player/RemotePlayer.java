package mmt.standin.net.minecraft.client.player;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.ProfilePublicKey;

/**
 * 1.18.2's RemotePlayer(ClientLevel, GameProfile) on 1.19.
 *
 * The 1.18.2 packet listener constructed a remote player with its level and profile. In 1.19 it also passes
 * the public key from that player's entry in the connection's player list. Use that entry for remote players
 * in the connected level. A local preview for a profile outside that list has no key.
 */
public class RemotePlayer extends net.minecraft.client.player.RemotePlayer {

    public RemotePlayer(ClientLevel level, GameProfile profile) {
        super(level, profile, publicKey(level, profile));
    }

    public RemotePlayer(ClientLevel level, GameProfile profile, ProfilePublicKey key) {
        super(level, profile, key);
    }

    public static net.minecraft.client.player.RemotePlayer init(ClientLevel level, GameProfile profile) {
        return new net.minecraft.client.player.RemotePlayer(level, profile, publicKey(level, profile));
    }

    private static ProfilePublicKey publicKey(ClientLevel level, GameProfile profile) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null || connection.getLevel() != level) {
            return null;
        }
        PlayerInfo info = connection.getPlayerInfo(profile.getId());
        return info == null ? null : info.getProfilePublicKey();
    }
}
