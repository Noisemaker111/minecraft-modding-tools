package mmt.standin.net.minecraft.client.player;

import net.minecraft.network.chat.Component;

/**
 * 1.19.2 sent signed chat and commands from LocalPlayer, with a component for chat preview.
 * 1.19.3 removed previews and signs and sends the original text from ClientPacketListener.
 */
public final class LocalPlayer {

    private LocalPlayer() {}

    public static void chatSigned(net.minecraft.client.player.LocalPlayer self, String message, Component preview) {
        self.connection.sendChat(message);
    }

    public static void commandSigned(net.minecraft.client.player.LocalPlayer self, String command, Component preview) {
        self.connection.sendCommand(command);
    }

    public static boolean commandUnsigned(net.minecraft.client.player.LocalPlayer self, String command) {
        return self.connection.sendUnsignedCommand(command);
    }
}
