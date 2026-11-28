package mmt.standin.net.minecraft.client.gui.components;

import java.util.function.Supplier;
import net.minecraft.network.chat.MutableComponent;

/**
 * 1.19.3's Button.CreateNarration on 1.19.2: the class itself, which 1.19.2 does not have (its buttons narrate their
 * message only).
 *
 * Read from both releases: 1.19.3 lets a button make its narration from the default one it is handed.
 */
@FunctionalInterface
public interface Button$CreateNarration {

    MutableComponent createNarrationMessage(Supplier defaultNarration);
}
