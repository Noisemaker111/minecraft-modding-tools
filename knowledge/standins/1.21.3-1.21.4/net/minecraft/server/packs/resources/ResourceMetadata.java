package mmt.standin.net.minecraft.server.packs.resources;

import java.util.Collection;
import java.util.Optional;
import mmt.standin.net.minecraft.server.packs.metadata.MetadataSectionSerializer;

/**
 * Both releases retrieve a section and copy selected sections. NeoForge's 1.21.4 primer (CC BY 4.0)
 * records the change from serializers to MetadataSectionType for getSection and copySections.
 */
public final class ResourceMetadata {
    private ResourceMetadata() {}

    public static Optional getSection(net.minecraft.server.packs.resources.ResourceMetadata self,
            MetadataSectionSerializer serializer) {
        return self.getSection(serializer.asType());
    }

    public static net.minecraft.server.packs.resources.ResourceMetadata copySections(
            net.minecraft.server.packs.resources.ResourceMetadata self, Collection sections) {
        return self.copySections(sections.stream().map(section ->
                section instanceof MetadataSectionSerializer serializer ? serializer.asType() : section).toList());
    }
}
