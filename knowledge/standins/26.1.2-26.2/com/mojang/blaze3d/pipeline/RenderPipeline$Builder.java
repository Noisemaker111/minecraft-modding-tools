package mmt.standin.com.mojang.blaze3d.pipeline;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Objects;

/**
 * 26.1.2's pipeline builder stored one vertex format and one primitive mode. 26.2's builder assigns a format
 * to a numbered binding and stores the topology separately. Old pipelines bind their sole vertex stream at 0.
 *
 * The 26.2 NeoForge primer (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md, CC BY 4.0) lists
 * "withVertexFormat -> withVertexBinding" and "VertexFormat$Mode -> PrimitiveTopology". The client jars show
 * 26.1.2 withVertexFormat setting both fields and 26.2's prepared render type binding its vertex stream at 0.
 */
public final class RenderPipeline$Builder {

    private RenderPipeline$Builder() {}

    public static RenderPipeline.Builder withVertexFormat(RenderPipeline.Builder self, VertexFormat format,
            PrimitiveTopology topology) {
        return self.withVertexBinding(0, Objects.requireNonNull(format)).withPrimitiveTopology(topology);
    }
}
