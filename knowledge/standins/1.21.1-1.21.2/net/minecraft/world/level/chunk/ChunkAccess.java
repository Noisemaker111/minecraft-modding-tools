package mmt.standin.net.minecraft.world.level.chunk;

/**
 * 1.21.1's ChunkAccess.setUnsaved(boolean) on 1.21.2.
 *
 * Read from both releases: 1.21.1 exposed setUnsaved(boolean) on ChunkAccess. 1.21.2 replaced it with markUnsaved()
 * (chunks are marked unsaved when modified and cleared only when serialized).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ChunkAccess#setUnsaved -> #markUnsaved.
 */
public final class ChunkAccess {

    private ChunkAccess() {}

    public static void setUnsaved(net.minecraft.world.level.chunk.ChunkAccess self, boolean unsaved) {
        if (unsaved) {
            self.markUnsaved();
        }
    }
}
