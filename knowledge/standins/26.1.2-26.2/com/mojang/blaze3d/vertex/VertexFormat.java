package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.vertex.VertexFormatElement;

/**
 * 26.1.2's offsetsByElement used an element's id and returned -1 when it was absent. In 26.2 the layout
 * identifies the attribute by name and stores its offset on the element in that layout. Read that offset
 * for the requested attribute and storage format, with the same absent value.
 */
public final class VertexFormat {

    private VertexFormat() {}

    public static int getOffset(com.mojang.blaze3d.vertex.VertexFormat self, VertexFormatElement element) {
        VertexFormatElement attribute = self.getElement(element.name());
        return attribute == null || attribute.format() != element.format() ? -1 : attribute.offset();
    }
}
