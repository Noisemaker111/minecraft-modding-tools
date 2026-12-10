package mmt.standin.net.neoforged.neoforge.client;

import net.minecraft.client.renderer.RenderType;

/**
 * 1.21.1's RenderTypeGroup.entityFabulous() on 1.21.2.
 *
 * NeoForge 21.1.268 has block, entity and entityFabulous slots; the two-argument constructor
 * uses the entity render type for both modes. NeoForge 21.2.1-beta has one entity slot for all modes.
 * Its empty group still has a null entity slot, as the old empty group's fabulous slot did.
 */
public final class RenderTypeGroup {

    private RenderTypeGroup() {}

    public static RenderType entityFabulous(net.neoforged.neoforge.client.RenderTypeGroup self) {
        return self.entity();
    }
}
