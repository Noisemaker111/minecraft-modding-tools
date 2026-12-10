package mmt.standin.net.fabricmc.fabric.api.client.command.v1;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;

/**
 * Fabric's client command v1 registration on 1.19's client command v2.
 *
 * Fabric API 0.77.0+1.18.2 put commands in a persistent public dispatcher from client initialization onward.
 * In 0.58.0+1.19 the client play handler creates a dispatcher on each connection and invokes the registration
 * callback before finalizing the tree. Keep the legacy registrations and add them to each connection's tree.
 */
public final class ClientCommandManager {

    public static final CommandDispatcher DISPATCHER = new CommandDispatcher(new LegacyRoot());

    static {
        ClientCommandRegistrationCallback registration = (dispatcher, context) -> {
            for (Object child : DISPATCHER.getRoot().getChildren()) {
                dispatcher.getRoot().addChild((CommandNode) child);
            }
        };
        ClientCommandRegistrationCallback.EVENT.register(registration);
    }

    private ClientCommandManager() {}

    public static CommandDispatcher DISPATCHER() {
        return DISPATCHER;
    }

    public static LiteralArgumentBuilder literal(String name) {
        return net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal(name);
    }

    public static RequiredArgumentBuilder argument(String name, ArgumentType type) {
        return net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument(name, type);
    }

    private static final class LegacyRoot extends RootCommandNode {

        @Override
        public void addChild(CommandNode child) {
            super.addChild(child);
            CommandDispatcher active = net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.getActiveDispatcher();
            if (active != null) {
                active.getRoot().addChild(child);
            }
        }
    }
}
