package mmt.standin.com.mojang.brigadier.builder;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.concurrent.CompletableFuture;
import mmt.standin.net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.CustomSuggestion;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.server.MinecraftServer;

/**
 * An argument built with brigadier itself reaches the same command tree, so it takes the game's own type too (Commands).
 * 26.4 also refuses a mod's own suggestion provider there: it goes in as a suggestion only the server can make, which
 * the client asks for, and still runs the mod's provider.
 */
public final class RequiredArgumentBuilder {
    public static com.mojang.brigadier.builder.RequiredArgumentBuilder argument(String name, ArgumentType type) {
        return com.mojang.brigadier.builder.RequiredArgumentBuilder.argument(name, Commands.Games.of(type));
    }

    public static com.mojang.brigadier.builder.RequiredArgumentBuilder suggests(com.mojang.brigadier.builder.RequiredArgumentBuilder self, SuggestionProvider provider) {
        if (provider == null || provider instanceof CustomSuggestion.BrigadierWrapper) {
            return self.suggests(provider);
        }
        return self.suggests(new Asked(provider).toBrigadier());
    }

    /** A mod's provider as the game's kind of suggestion; a client's own commands call it the same way. */
    public static final class Asked implements ServerOnlyCustomSuggestion {
        private final SuggestionProvider provider;

        public Asked(SuggestionProvider provider) {
            this.provider = provider;
        }

        public CompletableFuture generate(CommandContext context, SuggestionsBuilder builder) {
            try {
                return provider.getSuggestions(context, builder);
            } catch (Exception refused) {
                return CompletableFuture.failedFuture(refused);
            }
        }

        public CompletableFuture generate(MinecraftServer server, CommandContext context, SuggestionsBuilder builder) {
            return generate(context, builder);
        }
    }
}
