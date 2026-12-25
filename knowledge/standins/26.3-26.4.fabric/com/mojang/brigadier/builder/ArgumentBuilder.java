package mmt.standin.com.mojang.brigadier.builder;

import java.lang.reflect.Field;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.impl.permission.FabricPermissionCommandCheck;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionProviderCheck;

/**
 * 26.4 reads a command tree with objects that are not the command source, and refuses a requirement it does not know.
 * A mod's own test goes in as Fabric's kind of requirement, and is still given the source it was written for: the one the
 * object stands for. Where nothing stands behind the object (a function file being read), a test that needs the source
 * says no.
 */
public final class ArgumentBuilder {
    public static com.mojang.brigadier.builder.ArgumentBuilder requires(com.mojang.brigadier.builder.ArgumentBuilder self, Predicate requirement) {
        if (requirement == null || requirement instanceof PermissionProviderCheck || requirement instanceof FabricPermissionCommandCheck) {
            return self.requires(requirement);
        }
        return self.requires(new FabricPermissionCommandCheck(new Asked(requirement), requirement));
    }

    /** The mod's test, given the command source behind what the tree is read with. */
    public static final class Asked implements Predicate {
        private final Predicate requirement;

        public Asked(Predicate requirement) {
            this.requirement = requirement;
        }

        public boolean test(Object reader) {
            Object source = sourceOf(reader);
            try {
                return requirement.test(source == null ? reader : source);
            } catch (ClassCastException notASource) {
                if (source != null) {
                    throw notASource;
                }
                return false;
            }
        }

        private static Object sourceOf(Object reader) {
            if (reader instanceof CommandSourceStack) {
                return reader;
            }
            if (reader instanceof SuggestionContext && ((SuggestionContext) reader).entity() instanceof ServerPlayer) {
                return ((ServerPlayer) ((SuggestionContext) reader).entity()).createCommandSourceStack();
            }
            Object context = reader instanceof PermissionContextOwner ? ((PermissionContextOwner) reader).getPermissionContext() : null;
            Object held = held(context, "source");
            if (held != null) {
                return held;
            }
            Object entity = held(context, "entity");
            return entity instanceof ServerPlayer ? ((ServerPlayer) entity).createCommandSourceStack() : null;
        }

        /** What Fabric's context of a command source or of an entity was made from; null for any other context. */
        private static Object held(Object context, String name) {
            if (context == null) {
                return null;
            }
            try {
                Field field = context.getClass().getDeclaredField(name);
                field.setAccessible(true);
                return field.get(context);
            } catch (NoSuchFieldException another) {
                return null;
            } catch (IllegalAccessException closed) {
                throw new IllegalStateException(closed);
            }
        }
    }
}
