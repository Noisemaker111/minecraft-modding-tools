package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * 1.20.6's reusable BufferBuilder on 1.21. The old builder owned the backing memory and took a
 * mode and format at every begin. In 1.21 the memory is a ByteBufferBuilder and the mode and format
 * are final on the per-batch builder. Keep the legacy receiver's identity while a fresh native
 * builder writes each batch. This also preserves use of that receiver as a VertexConsumer.
 *
 * NeoForge's 1.21 primer (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md,
 * CC BY 4.0) describes this split: "The ByteBufferBuilder mostly handles the direct byte buffer
 * and any allocations necessary, while the BufferBuilder deals with the vertex data itself."
 */
public final class BufferBuilder {
    private BufferBuilder() {}

    public static com.mojang.blaze3d.vertex.BufferBuilder init(int capacity) {
        return new Reusable(new ByteBufferBuilder(capacity));
    }

    static com.mojang.blaze3d.vertex.BufferBuilder reuse(ByteBufferBuilder memory) {
        return new Reusable(memory);
    }

    public static void begin(com.mojang.blaze3d.vertex.BufferBuilder self, VertexFormat.Mode mode, VertexFormat format) {
        if (building(self)) {
            throw new IllegalStateException("Already building!");
        }
        if (!(self instanceof Reusable reusable)) {
            throw new IllegalStateException("This BufferBuilder was created for one batch");
        }
        self.buffer.checkOpen();
        reusable.batch = new com.mojang.blaze3d.vertex.BufferBuilder(self.buffer, mode, format);
    }

    public static boolean building(com.mojang.blaze3d.vertex.BufferBuilder self) {
        return self instanceof Reusable reusable ? reusable.batch != null : self.building;
    }

    public static void clear(com.mojang.blaze3d.vertex.BufferBuilder self) {
        self.buffer.clear();
    }

    public static void discard(com.mojang.blaze3d.vertex.BufferBuilder self) {
        self.buffer.discard();
    }

    public static void release(com.mojang.blaze3d.vertex.BufferBuilder self) {
        if (self.buffer.resultCount > 0) {
            throw new IllegalStateException("BufferBuilder closed with unused batches");
        }
        if (building(self)) {
            throw new IllegalStateException("Cannot close BufferBuilder while it is building");
        }
        self.buffer.close();
    }

    private static final class Reusable extends com.mojang.blaze3d.vertex.BufferBuilder {
        private com.mojang.blaze3d.vertex.BufferBuilder batch;

        Reusable(ByteBufferBuilder memory) {
            super(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        }

        private com.mojang.blaze3d.vertex.BufferBuilder active() {
            if (batch == null) {
                throw new IllegalStateException("Not building!");
            }
            return batch;
        }

        @Override
        public MeshData build() {
            MeshData mesh = active().build();
            batch = null;
            return mesh;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            active().addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            active().setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            active().setColor(argb);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            active().setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            active().setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setOverlay(int overlay) {
            active().setOverlay(overlay);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            active().setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setLight(int light) {
            active().setLight(light);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            active().setNormal(x, y, z);
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            active().addVertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
        }
    }
}
