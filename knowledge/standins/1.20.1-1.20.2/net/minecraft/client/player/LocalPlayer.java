package mmt.standin.net.minecraft.client.player;

/**
 * 1.20.1 LocalPlayer.getServerBrand read the brand set on the player by the play packet listener.
 * In 1.20.2 ClientCommonPacketListenerImpl consumes BrandPayload and carries the brand from
 * configuration into play in CommonListenerCookie. The play listener exposes it as serverBrand().
 * This follows the configuration stage described in Fabric's 1.20.2 update notes.
 */
public final class LocalPlayer {

    private LocalPlayer() {}

    public static String getServerBrand(net.minecraft.client.player.LocalPlayer self) {
        return self.connection.serverBrand();
    }
}
