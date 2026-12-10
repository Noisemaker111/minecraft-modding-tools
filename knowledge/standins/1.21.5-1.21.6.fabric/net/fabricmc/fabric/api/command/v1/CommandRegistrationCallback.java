package mmt.standin.net.fabricmc.fabric.api.command.v1;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.commands.Commands;

/**
 * The command registration event from Fabric API for 1.21.5 on 1.21.6.
 *
 * In fabric-command-api-v1 1.2.70, LegacyHandler forwarded the v2 event's dispatcher and whether the selection
 * equaled DEDICATED to the array-backed v1 event. Fabric API for 1.21.6 keeps v2 with the same selection,
 * so install the same forwarder when the stand-in event is first used.
 */
@FunctionalInterface
public interface CommandRegistrationCallback {

    Event EVENT = createEvent();

    private static Event createEvent() {
        Event event = EventFactory.createArrayBacked(CommandRegistrationCallback.class,
            listeners -> (CommandRegistrationCallback) (dispatcher, dedicated) -> {
                for (CommandRegistrationCallback callback : (CommandRegistrationCallback[]) listeners) {
                    callback.register(dispatcher, dedicated);
                }
            });
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register(
            (net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback) (dispatcher, context, selection) ->
                ((CommandRegistrationCallback) event.invoker()).register(dispatcher, selection == Commands.CommandSelection.DEDICATED));
        return event;
    }

    void register(CommandDispatcher dispatcher, boolean dedicated);
}
