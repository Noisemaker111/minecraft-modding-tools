package mmt.standin.net.neoforged.neoforge.common;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * NeoForge 21.8.57 ran workers in registration order on the server thread. A worker could
 * yield until the next tick or report it was finished. The manager used what remained of the
 * 50 ms tick, with at least 10 ms for work, and cleared workers on server stop.
 * NeoForge 21.9.16-beta retains the corresponding server lifecycle events.
 */
public class WorldWorkerManager {

    private static final List<IWorker> WORKERS = new ArrayList<>();
    private static long started = -1L;

    static {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, event -> tick(true));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(false));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> clear());
    }

    public interface IWorker {
        boolean hasWork();

        boolean doWork();
    }

    public static void tick(boolean before) {
        if (before) {
            started = System.nanoTime();
            return;
        }
        long now = System.nanoTime();
        long deadline = Math.max(now + TimeUnit.MILLISECONDS.toNanos(10), started + TimeUnit.MILLISECONDS.toNanos(50));
        int index = 0;
        IWorker worker = workerAt(index);
        while (worker != null && System.nanoTime() < deadline) {
            boolean continueWork = worker.doWork();
            if (!worker.hasWork()) {
                remove(worker);
            } else if (continueWork) {
                continue;
            } else {
                index++;
            }
            worker = workerAt(index);
        }
    }

    public static synchronized void addWorker(IWorker worker) {
        WORKERS.add(worker);
    }

    public static synchronized void clear() {
        WORKERS.clear();
    }

    private static synchronized IWorker workerAt(int index) {
        return index < WORKERS.size() ? WORKERS.get(index) : null;
    }

    private static synchronized void remove(IWorker worker) {
        WORKERS.remove(worker);
    }
}
