package mmt.standin.net.minecraft.network.chat.contents;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.DataResult;
import net.minecraft.commands.arguments.selector.SelectorPattern;

/**
 * 1.21.1's ScoreContents.getName() and ScoreContents(String, String) on 1.21.2.
 *
 * Read from both releases: 1.21.1 stored name as a String and exposed getName(). 1.21.2 made ScoreContents a record
 * with Either<SelectorPattern, String> name() and String objective(). Mapping Left(SelectorPattern) to pattern() and
 * Right(String) to itself gives the exact original name String.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ScoreContents now stores Either<SelectorPattern, String>.
 */
public final class ScoreContents {

    private ScoreContents() {}

    public static String getName(net.minecraft.network.chat.contents.ScoreContents self) {
        return (String) self.name().map(pattern -> ((SelectorPattern) pattern).pattern(), name -> (String) name);
    }

    public static net.minecraft.network.chat.contents.ScoreContents init(String name, String objective) {
        DataResult parsed = SelectorPattern.parse(name);
        Either either = parsed.result().isPresent() ? Either.left(parsed.result().get()) : Either.right(name);
        return new net.minecraft.network.chat.contents.ScoreContents(either, objective);
    }
}
