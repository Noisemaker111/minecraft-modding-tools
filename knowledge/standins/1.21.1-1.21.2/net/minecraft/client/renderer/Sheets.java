package mmt.standin.net.minecraft.client.renderer;

import net.minecraft.client.renderer.RenderType;

/**
 * 1.21.1's Sheets.translucentCullBlockSheet() on 1.21.2.
 *
 * Read from both releases: 1.21.1 had translucentCullBlockSheet() (culling translucent item/block sheet) and
 * translucentItemSheet() (non-culling). 1.21.2 unified them into TRANSLUCENT_ITEM_CULL_BLOCK_SHEET returned by
 * Sheets.translucentItemSheet().
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Sheets#translucentCullBlockSheet was merged into Sheets#translucentItemSheet.
 */
public final class Sheets {

    private Sheets() {}

    public static RenderType translucentCullBlockSheet() {
        return net.minecraft.client.renderer.Sheets.translucentItemSheet();
    }
}
