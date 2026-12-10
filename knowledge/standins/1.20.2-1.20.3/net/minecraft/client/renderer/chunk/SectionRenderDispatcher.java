package mmt.standin.net.minecraft.client.renderer.chunk;

/**
 * 1.20.2's SectionRenderDispatcher.getFreeBufferCount read its freeBufferCount field.
 * 1.20.3's getter reads the same count from the section buffer pool. Fabric's 1.20.3 update post does not cover the pool.
 */
public final class SectionRenderDispatcher {

    private SectionRenderDispatcher() {}

    public static int freeBufferCount(net.minecraft.client.renderer.chunk.SectionRenderDispatcher dispatcher) {
        return dispatcher.getFreeBufferCount();
    }
}
