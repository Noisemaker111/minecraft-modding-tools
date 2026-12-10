package mmt.standin.net.minecraft.network.chat;

import com.mojang.serialization.DataResult;
import java.util.Optional;
import net.minecraft.commands.arguments.selector.SelectorPattern;
import net.minecraft.network.chat.MutableComponent;

/**
 * 1.21.1's Component.selector(String, Optional) on 1.21.2.
 *
 * Read from both releases: 1.21.1 accepted a raw selector String in Component.selector(String, Optional) and parsed it
 * lazily (keeping null EntitySelector if parsing failed). 1.21.2 parses eagerly into SelectorPattern via
 * SelectorPattern.parse(String) and takes Component.selector(SelectorPattern, Optional). Parsing with fallback to
 * new SelectorPattern(pattern, null) preserves 1.21.1's behavior on both valid and invalid patterns.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): SelectorContents and Component#selector now use SelectorPattern.
 */
public final class Component {

    private Component() {}

    public static MutableComponent selector(String pattern, Optional separator) {
        DataResult parsed = SelectorPattern.parse(pattern);
        SelectorPattern selector = (SelectorPattern) parsed.result().orElseGet(() -> new SelectorPattern(pattern, null));
        return net.minecraft.network.chat.Component.selector(selector, separator);
    }
}
