package mmt.standin.net.minecraft.client.gui.components;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationSupplier;
import net.minecraft.network.chat.Component;

/**
 * 1.19.3's Tooltip on 1.19.2: the class itself, its code 1.19.3's as it reads.
 *
 * Read from both releases: 1.19.3 added Tooltip, a widget's hover text and its narration, split to 170 wide by the
 * client's font. 1.19.2 has none; its buttons draw hover text through Button.OnTooltip. Font.split and the narration
 * classes it uses are 1.19.2's too.
 */
public final class Tooltip implements NarrationSupplier {

    private final Component message;
    private List cachedTooltip;
    private final Component narration;

    private Tooltip(Component message, Component narration) {
        this.message = message;
        this.narration = narration;
    }

    public static Tooltip create(Component message, Component narration) {
        return new Tooltip(message, narration);
    }

    public static Tooltip create(Component message) {
        return new Tooltip(message, message);
    }

    @Override
    public void updateNarration(NarrationElementOutput output) {
        if (narration != null) {
            output.add(NarratedElementType.HINT, narration);
        }
    }

    public List toCharSequence(Minecraft minecraft) {
        if (cachedTooltip == null) {
            cachedTooltip = splitTooltip(minecraft, message);
        }
        return cachedTooltip;
    }

    public static List splitTooltip(Minecraft minecraft, Component message) {
        return minecraft.font.split(message, 170);
    }
}
