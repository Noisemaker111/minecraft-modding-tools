package mmt.standin.net.fabricmc.fabric.api.registry;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

/**
 * Fabric API for 1.21.5's fabric-commands-v0 CommandRegistry on 1.21.6.
 *
 * The old register method installed a v2 callback, forwarding the dispatcher when the command was available in
 * every environment or the selection included dedicated commands. The v2 callback still receives that selection
 * on 1.21.6, where the v0 class itself is gone.
 */
public class CommandRegistry {

    public static final CommandRegistry INSTANCE = new CommandRegistry();

    public void register(boolean dedicated, Consumer consumer) {
        CommandRegistrationCallback.EVENT.register((CommandRegistrationCallback) (dispatcher, context, selection) -> {
            if (!dedicated || selection.includeDedicated) {
                consumer.accept(dispatcher);
            }
        });
    }
}
