package mmt.standin.net.minecraft.client.renderer.item;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.RandomAccess;
import net.minecraft.client.renderer.item.ItemStackRenderState.LayerRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;

/**
 * The 26.2 item layer returned its live quad list for callers to populate or edit. In 26.3 a layer
 * stores an ItemQuads and submits its solid and translucent groups separately. Expose the full
 * list and rebuild those groups with ItemQuads.split after an edit.
 *
 * The NeoForge 26.3 primer describes prepareQuadList being replaced by setQuads and the new
 * solid, translucent, and full quad lists.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class ItemStackRenderState$LayerRenderState {

    private ItemStackRenderState$LayerRenderState() {}

    public static List prepareQuadList(LayerRenderState self) {
        return new QuadList(self);
    }

    private static final class QuadList extends AbstractList<BakedQuad> implements RandomAccess {
        private final LayerRenderState layer;

        QuadList(LayerRenderState layer) {
            this.layer = layer;
        }

        @Override
        public BakedQuad get(int index) {
            return (BakedQuad) layer.quads.all().get(index);
        }

        @Override
        public int size() {
            return layer.quads.all().size();
        }

        @Override
        public BakedQuad set(int index, BakedQuad quad) {
            List<BakedQuad> quads = new ArrayList<>(layer.quads.all());
            BakedQuad previous = quads.set(index, quad);
            layer.setQuads(ItemQuads.split(quads));
            return previous;
        }

        @Override
        public void add(int index, BakedQuad quad) {
            List<BakedQuad> quads = new ArrayList<>(layer.quads.all());
            quads.add(index, quad);
            layer.setQuads(ItemQuads.split(quads));
            modCount++;
        }

        @Override
        public boolean addAll(Collection<? extends BakedQuad> additions) {
            return addAll(size(), additions);
        }

        @Override
        public boolean addAll(int index, Collection<? extends BakedQuad> additions) {
            List<BakedQuad> quads = new ArrayList<>(layer.quads.all());
            if (!quads.addAll(index, additions)) {
                return false;
            }
            layer.setQuads(ItemQuads.split(quads));
            modCount++;
            return true;
        }

        @Override
        public BakedQuad remove(int index) {
            List<BakedQuad> quads = new ArrayList<>(layer.quads.all());
            BakedQuad previous = quads.remove(index);
            layer.setQuads(ItemQuads.split(quads));
            modCount++;
            return previous;
        }

        @Override
        protected void removeRange(int fromIndex, int toIndex) {
            List<BakedQuad> quads = new ArrayList<>(layer.quads.all());
            quads.subList(fromIndex, toIndex).clear();
            layer.setQuads(ItemQuads.split(quads));
            modCount++;
        }
    }
}
