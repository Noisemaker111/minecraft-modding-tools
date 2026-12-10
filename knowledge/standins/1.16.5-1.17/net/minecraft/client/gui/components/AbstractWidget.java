package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** 1.16.5's widget base with the default narration that 1.17's Button supplies. */
public abstract class AbstractWidget extends net.minecraft.client.gui.components.AbstractWidget {
    public AbstractWidget(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Override
    public void updateNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
