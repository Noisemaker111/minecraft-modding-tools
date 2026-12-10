package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * 26.1.2's Tesselator on 26.2. The old class owns one reusable CPU buffer; begin creates a BufferBuilder over it,
 * and clear resets that buffer. The 26.2 client removes the class and its startup init call, but keeps both builders.
 * Create the shared instance on demand and pass the topology through unchanged.
 */
public class Tesselator {

    private final ByteBufferBuilder buffer;
    private static Tesselator instance;

    public Tesselator() {
        this(768 * 1024);
    }

    public Tesselator(int capacity) {
        buffer = new ByteBufferBuilder(capacity);
    }

    public static synchronized void init() {
        if (instance != null) {
            throw new IllegalStateException("Tesselator has already been initialized");
        }
        instance = new Tesselator();
    }

    public static synchronized Tesselator getInstance() {
        if (instance == null) {
            init();
        }
        return instance;
    }

    public BufferBuilder begin(PrimitiveTopology topology, VertexFormat format) {
        return new BufferBuilder(buffer, topology, format);
    }

    public void clear() {
        buffer.clear();
    }
}
