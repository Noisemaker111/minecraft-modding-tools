package mmt.standin.com.mojang.brigadier.builder;

import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.PermissionSetSupplier;
import net.minecraft.server.permissions.Permissions;
import net.neoforged.neoforge.server.permission.handler.IPermissionSetSupplierExtension;
import net.neoforged.neoforge.server.permission.handler.NeoPermissionProviderCheck;

/**
 * 26.4 reads a command tree with objects that are not the command source, and refuses a requirement it does not know.
 * A mod's own test goes in as NeoForge's kind of requirement, and is still given the source it was written for: the
 * player's, where a player reads the tree. NeoForge's reader for the console holds no source, so a test that needs one
 * is not run there: a reader with every permission is let through, any other is not.
 */
public final class ArgumentBuilder {
    public static com.mojang.brigadier.builder.ArgumentBuilder requires(com.mojang.brigadier.builder.ArgumentBuilder self, Predicate requirement) {
        if (requirement == null || requirement instanceof PermissionProviderCheck || requirement instanceof NeoPermissionProviderCheck) {
            return self.requires(requirement);
        }
        return self.requires(new NeoPermissionProviderCheck(new Asked(requirement)));
    }

    /** The mod's test, given the command source behind what the tree is read with. */
    public static final class Asked implements Predicate {
        private final Predicate requirement;

        public Asked(Predicate requirement) {
            this.requirement = requirement;
        }

        public boolean test(Object reader) {
            Object source = reader;
            if (!(reader instanceof CommandSourceStack) && reader instanceof IPermissionSetSupplierExtension) {
                ServerPlayer player = ((IPermissionSetSupplierExtension) reader).player();
                if (player != null) {
                    source = player.createCommandSourceStack();
                }
            }
            try {
                return requirement.test(source);
            } catch (ClassCastException notASource) {
                if (source instanceof CommandSourceStack) {
                    throw notASource;
                }
                return reader instanceof PermissionSetSupplier && ((PermissionSetSupplier) reader).permissions().hasPermission(Permissions.COMMANDS_OWNER);
            }
        }
    }
}
