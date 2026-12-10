package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationSupplier;

/** 1.16.5's selection-list base with 1.17's hovered-then-selected narration dispatch. */
public abstract class AbstractSelectionList extends net.minecraft.client.gui.components.AbstractSelectionList {
    public AbstractSelectionList(Minecraft minecraft, int width, int height, int top, int bottom, int itemHeight) {
        super(minecraft, width, height, top, bottom, itemHeight);
    }

    @Override
    public void updateNarration(NarrationElementOutput output) {
        Entry entry = getHovered();
        if (entry == null) {
            entry = getSelected();
        }
        if (entry != null) {
            narrateListElementPosition(output.nest(), entry);
            if (entry instanceof NarrationSupplier) {
                ((NarrationSupplier) entry).updateNarration(output);
            }
        }
    }
}
