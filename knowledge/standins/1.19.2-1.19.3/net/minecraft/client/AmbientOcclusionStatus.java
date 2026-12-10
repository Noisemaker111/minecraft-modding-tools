package mmt.standin.net.minecraft.client;

import net.minecraft.util.OptionEnum;

/**
 * 1.19.2's serialized ambient-occlusion choices. The 1.19.3 Options jar uses a boolean for rendering,
 * so old callers still need the three values when decoding their own saved configuration.
 */
public enum AmbientOcclusionStatus implements OptionEnum {
    OFF(0, "options.ao.off"),
    MIN(1, "options.ao.min"),
    MAX(2, "options.ao.max");

    private static final AmbientOcclusionStatus[] BY_ID = values();
    private final int id;
    private final String key;

    AmbientOcclusionStatus(int id, String key) {
        this.id = id;
        this.key = key;
    }

    @Override
    public int getId() {
        return id;
    }

    @Override
    public String getKey() {
        return key;
    }

    public static AmbientOcclusionStatus byId(int id) {
        return BY_ID[Math.floorMod(id, BY_ID.length)];
    }
}
