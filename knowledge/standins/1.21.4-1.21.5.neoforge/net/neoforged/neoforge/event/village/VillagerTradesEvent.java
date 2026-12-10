package mmt.standin.net.neoforged.neoforge.event.village;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.npc.VillagerProfession;

/**
 * NeoForge 21.4's VillagerTradesEvent.getType returned the profession itself.
 * NeoForge 21.5 returns its key, which looks up the same profession in the built-in registry.
 * The NeoForge 1.21.5 primer describes the switch to profession keys in the villager trade table.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class VillagerTradesEvent {

    private VillagerTradesEvent() {}

    public static VillagerProfession getType(net.neoforged.neoforge.event.village.VillagerTradesEvent self) {
        return (VillagerProfession) BuiltInRegistries.VILLAGER_PROFESSION.getValue(self.getType());
    }
}
