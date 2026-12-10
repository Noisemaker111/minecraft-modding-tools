package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;

/**
 * The two float elements in 26.1.2's VertexFormatElement table are the same three position floats and two
 * UV floats that 26.2's DefaultVertexFormat attaches to the Position and UV0 attributes. The old UV field
 * aliases UV0. The element's byte size is the size of its GPU format in the new representation.
 */
public final class VertexFormatElement {

    private VertexFormatElement() {}

    public static com.mojang.blaze3d.vertex.VertexFormatElement POSITION() {
        return DefaultVertexFormat.POSITION.getElement(DefaultVertexFormat.POSITION_SEMANTIC_NAME);
    }

    public static com.mojang.blaze3d.vertex.VertexFormatElement UV() {
        return UV0();
    }

    public static com.mojang.blaze3d.vertex.VertexFormatElement UV0() {
        return DefaultVertexFormat.POSITION_TEX.getElement(DefaultVertexFormat.UV0_SEMANTIC_NAME);
    }

    public static int byteSize(com.mojang.blaze3d.vertex.VertexFormatElement self) {
        return self.format().blockSize();
    }
}
