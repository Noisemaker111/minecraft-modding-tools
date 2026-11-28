package mmt.standin.com.mojang.serialization;

import java.util.function.Function;

/**
 * DataFixerUpper 7.0.14's MapCodec.validate (1.20.5's) on 6.0.8 (1.20.4's), for a port back: 7.0's body,
 * flatXmap(checker, checker), which 6.0's MapCodec has. Read from both libraries' files; the game's primer does not
 * cover DataFixerUpper.
 */
public final class MapCodec {

    private MapCodec() {}

    public static com.mojang.serialization.MapCodec validate(com.mojang.serialization.MapCodec self, Function checker) {
        return self.flatXmap(checker, checker);
    }
}
