package mmt.standin.net.neoforged.neoforge.client.event;

/**
 * The singleton stage tokens in NeoForge 21.5.101's RenderLevelStageEvent.Stage, represented by event subtypes in
 * NeoForge 21.6.20-beta. The three legacy opaque tokens select the same event after the combined opaque draw.
 */
public final class RenderLevelStageEvent$Stage {

    public static final RenderLevelStageEvent$Stage AFTER_SKY = new RenderLevelStageEvent$Stage("after_sky");
    public static final RenderLevelStageEvent$Stage AFTER_CUTOUT_BLOCKS = new RenderLevelStageEvent$Stage("after_cutout_blocks");
    public static final RenderLevelStageEvent$Stage AFTER_SOLID_BLOCKS = AFTER_CUTOUT_BLOCKS;
    public static final RenderLevelStageEvent$Stage AFTER_CUTOUT_MIPPED_BLOCKS_BLOCKS = AFTER_CUTOUT_BLOCKS;
    public static final RenderLevelStageEvent$Stage AFTER_ENTITIES = new RenderLevelStageEvent$Stage("after_entities");
    public static final RenderLevelStageEvent$Stage AFTER_BLOCK_ENTITIES = new RenderLevelStageEvent$Stage("after_block_entities");
    public static final RenderLevelStageEvent$Stage AFTER_TRANSLUCENT_BLOCKS = new RenderLevelStageEvent$Stage("after_translucent_blocks");
    public static final RenderLevelStageEvent$Stage AFTER_TRIPWIRE_BLOCKS = new RenderLevelStageEvent$Stage("after_tripwire_blocks");
    public static final RenderLevelStageEvent$Stage AFTER_PARTICLES = new RenderLevelStageEvent$Stage("after_particles");
    public static final RenderLevelStageEvent$Stage AFTER_WEATHER = new RenderLevelStageEvent$Stage("after_weather");
    public static final RenderLevelStageEvent$Stage AFTER_LEVEL = new RenderLevelStageEvent$Stage("after_level");

    private final String name;

    private RenderLevelStageEvent$Stage(String name) {
        this.name = "minecraft:" + name;
    }

    @Override
    public String toString() {
        return name;
    }
}
