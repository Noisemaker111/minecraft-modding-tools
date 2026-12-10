package mmt.standin.net.minecraft.server.players;

import com.mojang.authlib.GameProfile;
import java.util.Optional;
import net.minecraft.server.players.ProfileResolver;

/**
 * 1.21.8's GameProfileCache provided a synchronous lookup by name. In 1.21.9,
 * ProfileResolver performs that lookup through the server's services. Use the same resolver
 * as the game so requests share its lookup policy and caches.
 */
public final class GameProfileCache {

    private final ProfileResolver resolver;

    public GameProfileCache(ProfileResolver resolver) {
        this.resolver = resolver;
    }

    public Optional<GameProfile> get(String name) {
        return resolver.fetchByName(name);
    }

}
