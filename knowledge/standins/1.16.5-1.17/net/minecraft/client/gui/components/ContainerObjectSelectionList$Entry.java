package mmt.standin.net.minecraft.client.gui.components;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.narration.NarratableEntry;

/** 1.16.5 container rows list their children. In 1.17 the row narrates the children that support narration. */
public abstract class ContainerObjectSelectionList$Entry extends ContainerObjectSelectionList.Entry {
    @Override
    public List narratables() {
        List<NarratableEntry> entries = new ArrayList<>();
        for (Object child : children()) {
            if (child instanceof NarratableEntry) {
                entries.add((NarratableEntry) child);
            }
        }
        return entries;
    }
}
