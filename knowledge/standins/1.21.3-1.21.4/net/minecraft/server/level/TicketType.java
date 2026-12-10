package mmt.standin.net.minecraft.server.level;

import java.util.Comparator;

/**
 * The old game initialized POST_TELEPORT with integer ordering and a five-tick lifetime. The 1.21.4 game still
 * exposes the same factory and accepts such tickets in the region ticket API. Keep a single ticket type for
 * additions and removals through each ported jar. NeoForge's 1.21.4 primer (CC BY 4.0) lists POST_TELEPORT as removed.
 */
public final class TicketType {
    private static final net.minecraft.server.level.TicketType POST_TELEPORT =
            net.minecraft.server.level.TicketType.create("post_teleport", Comparator.<Integer>naturalOrder(), 5);

    private TicketType() {}

    public static net.minecraft.server.level.TicketType POST_TELEPORT() {
        return POST_TELEPORT;
    }
}
