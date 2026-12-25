package mmt.standin.net.minecraft.client.gui.screens;

import java.util.List;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationTrigger;

/** 26.4 asks what set narration off. SYSTEM ranks focused, then hovered, as the one rule before it did. */
public final class Screen {
    public static net.minecraft.client.gui.screens.Screen.NarratableSearchResult findNarratableWidget(List entries, NarratableEntry focused) {
        return net.minecraft.client.gui.screens.Screen.findNarratableWidget(entries, focused, NarrationTrigger.SYSTEM);
    }
}
