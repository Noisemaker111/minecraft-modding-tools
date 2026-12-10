package mmt.standin.net.neoforged.neoforge.common.world;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import mmt.standin.net.minecraft.world.level.biome.MobSpawnSettings$SpawnerData.Weights;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings.Builder;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;

/**
 * NeoForge 21.4 exposed the biome spawn builder's mutable list. NeoForge 21.5 exposes the category's
 * WeightedList.Builder. Preserve list mutations by replacing the category's builder with the edited entries.
 * The NeoForge 1.21.5 primer describes the move from weighted spawn entries to separately supplied weights.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class MobSpawnSettingsBuilder {

    private MobSpawnSettingsBuilder() {}

    public static List getSpawner(net.neoforged.neoforge.common.world.MobSpawnSettingsBuilder self, MobCategory category) {
        if (self.getSpawner(category) == null) {
            return null;
        }
        return new SpawnList(self, category);
    }

    private static final class SpawnList extends AbstractList<SpawnerData> {

        private final net.neoforged.neoforge.common.world.MobSpawnSettingsBuilder owner;
        private final MobCategory category;

        private SpawnList(net.neoforged.neoforge.common.world.MobSpawnSettingsBuilder owner, MobCategory category) {
            this.owner = owner;
            this.category = category;
        }

        private List<Weighted> entries() {
            return owner.getSpawner(category).result.build();
        }

        private void replace(List<Weighted> entries) {
            WeightedList.Builder updated = WeightedList.builder();
            updated.result.addAll(entries);
            ((Builder) owner).spawners.put(category, updated);
        }

        @Override
        public int size() {
            return entries().size();
        }

        @Override
        public SpawnerData get(int index) {
            return Weights.unwrap(entries().get(index));
        }

        @Override
        public int indexOf(Object spawn) {
            List<Weighted> entries = entries();
            for (int i = 0; i < entries.size(); i++) {
                if (Weights.unwrap(entries.get(i)) == spawn) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public int lastIndexOf(Object spawn) {
            List<Weighted> entries = entries();
            for (int i = entries.size() - 1; i >= 0; i--) {
                if (Weights.unwrap(entries.get(i)) == spawn) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public boolean remove(Object spawn) {
            int index = indexOf(spawn);
            if (index < 0) {
                return false;
            }
            remove(index);
            return true;
        }

        @Override
        public void add(int index, SpawnerData spawn) {
            List<Weighted> entries = new ArrayList<>(entries());
            entries.add(index, new Weighted(spawn, Weights.weightOf(spawn)));
            replace(entries);
            modCount++;
        }

        @Override
        public SpawnerData set(int index, SpawnerData spawn) {
            List<Weighted> entries = new ArrayList<>(entries());
            Weighted previous = entries.set(index, new Weighted(spawn, Weights.weightOf(spawn)));
            replace(entries);
            return Weights.unwrap(previous);
        }

        @Override
        public SpawnerData remove(int index) {
            List<Weighted> entries = new ArrayList<>(entries());
            Weighted removed = entries.remove(index);
            replace(entries);
            modCount++;
            return Weights.unwrap(removed);
        }
    }
}
