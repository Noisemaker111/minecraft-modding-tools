package mmt.standin.net.minecraft.world.entity.item;

import java.util.UUID;
import net.minecraft.world.entity.EntityReference;

/**
 * 1.21.5's ItemEntity.thrower field on 1.21.6.
 *
 * The old field held the thrower's UUID or null. In 1.21.6 ItemEntity keeps an EntityReference, which retains the UUID
 * even when the entity is unloaded. Reading getUUID or constructing a UUID-backed reference preserves unresolved
 * throwers as well as a cleared field.
 */
public final class ItemEntity {

    private ItemEntity() {}

    public static UUID thrower(net.minecraft.world.entity.item.ItemEntity self) {
        EntityReference reference = self.thrower;
        return reference == null ? null : reference.getUUID();
    }

    public static void thrower(net.minecraft.world.entity.item.ItemEntity self, UUID id) {
        self.thrower = id == null ? null : new EntityReference(id);
    }
}
