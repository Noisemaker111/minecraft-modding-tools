package mmt.standin.net.minecraft.client.renderer.blockentity;

import net.minecraft.client.Camera;

/**
 * In 1.21.11 prepare(Camera) saved camera.position(). In 26.1 prepare takes that position directly,
 * as the NeoForge 26.1 primer documents under BlockEntityRenderDispatcher.
 */
public final class BlockEntityRenderDispatcher {

    private BlockEntityRenderDispatcher() {}

    public static void prepare(net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher self, Camera camera) {
        self.prepare(camera.position());
    }
}
