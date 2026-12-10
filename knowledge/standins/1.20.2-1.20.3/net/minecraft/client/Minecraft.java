package mmt.standin.net.minecraft.client;

import net.minecraft.CrashReport;

/**
 * 1.20.2's Minecraft.crash reads the singleton's game directory, writes the report and exits.
 * 1.20.3 takes the client and directory as explicit parameters and also shuts down sound before exiting.
 * Fabric's 1.20.3 update post does not cover this change.
 */
public final class Minecraft {

    private Minecraft() {}

    public static void crash(CrashReport report) {
        var client = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.client.Minecraft.crash(client, client.gameDirectory, report);
    }
}
