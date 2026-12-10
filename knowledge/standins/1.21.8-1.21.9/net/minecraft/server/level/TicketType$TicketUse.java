package mmt.standin.net.minecraft.server.level;

/**
 * The three uses of a 1.21.8 ticket. 1.21.9 spells these as independent
 * loading and simulation bits. TicketType converts between the two forms.
 */
public enum TicketType$TicketUse {
    LOADING,
    SIMULATION,
    LOADING_AND_SIMULATION
}
