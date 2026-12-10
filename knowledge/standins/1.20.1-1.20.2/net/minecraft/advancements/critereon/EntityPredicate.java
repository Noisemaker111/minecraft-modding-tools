package mmt.standin.net.minecraft.advancements.critereon;

import com.google.gson.JsonObject;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/**
 * 1.20.1 EntityPredicate.fromJson returned the decoded context predicate or ANY when the property
 * was absent. 1.20.2 decodes the same property and returns an Optional. A predicate with no loot
 * conditions is the same always-matching predicate that 1.20.1 used for ANY.
 */
public final class EntityPredicate {

    private static final ContextAwarePredicate ANY = ContextAwarePredicate.create(new LootItemCondition[0]);

    private EntityPredicate() {}

    public static ContextAwarePredicate fromJson(JsonObject json, String name, DeserializationContext context) {
        return (ContextAwarePredicate) net.minecraft.advancements.critereon.EntityPredicate.fromJson(json, name, context).orElse(ANY);
    }
}
