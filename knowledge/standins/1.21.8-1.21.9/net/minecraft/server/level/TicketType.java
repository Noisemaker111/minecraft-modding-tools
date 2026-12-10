package mmt.standin.net.minecraft.server.level;

/**
 * The 1.21.8 constructor stored a timeout, persistence boolean, and TicketUse. Its doesLoad and
 * doesSimulate tested the enum for the respective use or LOADING_AND_SIMULATION. 1.21.9 retains the
 * timeout and exposes the same tests as bits, as described in NeoForge's 1.21.9 primer
 * (https://github.com/neoforged/.github/blob/main/primers/1.21.9/index.md).
 */
public final class TicketType {

    private TicketType() {}

    public static net.minecraft.server.level.TicketType init(long timeout, boolean persist, TicketType$TicketUse use) {
        int flags = persist ? net.minecraft.server.level.TicketType.FLAG_PERSIST : 0;
        if (use == TicketType$TicketUse.LOADING || use == TicketType$TicketUse.LOADING_AND_SIMULATION) {
            flags |= net.minecraft.server.level.TicketType.FLAG_LOADING;
        }
        if (use == TicketType$TicketUse.SIMULATION || use == TicketType$TicketUse.LOADING_AND_SIMULATION) {
            flags |= net.minecraft.server.level.TicketType.FLAG_SIMULATION;
        }
        return new net.minecraft.server.level.TicketType(timeout, flags);
    }

    public static TicketType$TicketUse use(net.minecraft.server.level.TicketType self) {
        if (self.doesLoad()) {
            return self.doesSimulate() ? TicketType$TicketUse.LOADING_AND_SIMULATION : TicketType$TicketUse.LOADING;
        }
        return self.doesSimulate() ? TicketType$TicketUse.SIMULATION : null;
    }
}
