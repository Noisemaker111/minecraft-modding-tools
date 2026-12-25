package mmt.standin.net.minecraft.client.gui.screens.inventory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

/**
 * 26.3's slot lookup and click of AbstractContainerScreen on 26.4.
 *
 * Read from both releases. 26.3's getHoveredSlot(x, y) was the first active slot of the menu under that place. 26.4 draws
 * each slot as a SlotWidget inside a SlotGroup among the screen's children, and its own getHoveredSlot() is the first of
 * those widgets the mouse is over (SlotWidget.isMouseOver, false while inactive); this asks them about the place given.
 *
 * 26.3's slotClicked(slot, slotId, button, input) sent the click for slot.index, or slotId where slot is null. 26.4's
 * takes the slot's widget and does the same, so the screen's own override still sees it. A slot with no widget gets what
 * 26.3's base method did: the click for its index goes to the server.
 *
 * 26.3 kept the hovered slot in a field, set each frame to getHoveredSlot at the mouse. 26.4 has no field and asks its
 * widgets for the mouse's place when it needs the slot; reading the old field does the same here.
 */
public final class AbstractContainerScreen {

    private AbstractContainerScreen() {}

    private static SlotWidget widget(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen self, Slot slot, double x, double y) {
        for (Object group : self.children()) {
            if (group instanceof SlotGroup slots) {
                for (Object child : slots.children()) {
                    SlotWidget widget = (SlotWidget) child;
                    if (slot != null ? widget.slot() == slot : widget.isMouseOver(x, y)) {
                        return widget;
                    }
                }
            }
        }
        return null;
    }

    public static Slot getHoveredSlot(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen self, double x, double y) {
        SlotWidget widget = widget(self, null, x, y);
        return widget == null ? null : widget.slot();
    }

    public static Slot hoveredSlot(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen self) {
        Minecraft minecraft = Minecraft.getInstance();
        return getHoveredSlot(self, minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
    }

    public static void slotClicked(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen self, Slot slot, int slotId, int button, ContainerInput input) {
        SlotWidget widget = slot == null ? null : widget(self, slot, 0, 0);
        if (slot == null || widget != null) {
            self.slotClicked(widget, slotId, button, input);
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.gameMode.handleContainerInput(self.getMenu().containerId, slot.index, button, input, minecraft.player);
    }
}
