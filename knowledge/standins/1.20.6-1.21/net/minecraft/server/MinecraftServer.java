package mmt.standin.net.minecraft.server;

import java.io.File;

/**
 * Minecraft 1.20.6 returns a File for the server directory. Minecraft 1.21 gets
 * a Path, using an empty path where 1.20.6 used ".". Keep "." when converting
 * that default back to a File so it can be opened as a directory.
 * NeoForge's 1.21 primer notes "getServerDirectory, getFile
 * now returns a Path":
 * https://github.com/neoforged/.github/blob/661686cd9d2fed1900368a9492ce81f11dca5664/primers/1.21/index.md
 */
public final class MinecraftServer {
    private MinecraftServer() {}

    public static File getServerDirectory(net.minecraft.server.MinecraftServer self) {
        File directory = self.getServerDirectory().toFile();
        return directory.getPath().isEmpty() ? new File(".") : directory;
    }
}
