package mmt.standin.net.minecraft.network.chat.contents;

import com.mojang.serialization.DataResult;
import java.util.Optional;
import net.minecraft.commands.arguments.selector.SelectorPattern;

/**
 * 1.21.1's SelectorContents.getPattern() and SelectorContents(String, Optional) on 1.21.2.
 *
 * Read from both releases: 1.21.1 stored pattern as a String and exposed getPattern(). 1.21.2 made SelectorContents a
 * record holding SelectorPattern selector() and Optional<Component> separator(), where SelectorPattern.pattern() holds
 * the exact pattern String.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): SelectorContents now stores SelectorPattern.
 */
public final class SelectorContents {

    private SelectorContents() {}

    public static String getPattern(net.minecraft.network.chat.contents.SelectorContents self) {
        return self.selector().pattern();
    }

    public static net.minecraft.network.chat.contents.SelectorContents init(String pattern, Optional separator) {
        DataResult parsed = SelectorPattern.parse(pattern);
        SelectorPattern selector = (SelectorPattern) parsed.result().orElseGet(() -> new SelectorPattern(pattern, null));
        return new net.minecraft.network.chat.contents.SelectorContents(selector, separator);
    }
}
