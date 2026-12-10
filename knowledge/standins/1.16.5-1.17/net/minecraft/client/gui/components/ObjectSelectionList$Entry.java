package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextComponent;

/** 1.16.5's object-list entries supplied no narration text. 1.17 still narrates their position in the list. */
public abstract class ObjectSelectionList$Entry extends ObjectSelectionList.Entry {
    @Override
    public Component getNarration() {
        return TextComponent.EMPTY;
    }
}
