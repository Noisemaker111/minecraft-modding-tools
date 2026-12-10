package mmt.standin.net.minecraft.world;

/**
 * 1.21.1's InteractionResult.CONSUME_PARTIAL on 1.21.2.
 *
 * Read from both releases: 1.21.1 had CONSUME_PARTIAL (consumesAction() == true, shouldAwardStats() == false, no swing).
 * 1.21.2 turned InteractionResult into a sealed interface and merged CONSUME_PARTIAL into InteractionResult.CONSUME.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): InteractionResult.CONSUME_PARTIAL was removed in favor of CONSUME.
 */
public final class InteractionResult {

    private InteractionResult() {}

    public static net.minecraft.world.InteractionResult CONSUME_PARTIAL() {
        return net.minecraft.world.InteractionResult.CONSUME;
    }
}
