import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.concurrent.TimeUnit;

public final class WatchCalls {
    private static void await(WatchService watcher, WatchKey expectedKey, WatchEvent.Kind<Path> kind,
                              Path expectedName) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            var key = watcher.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            if (key == null) break;
            if (key != expectedKey) throw new AssertionError("unexpected key");
            boolean found = false;
            for (var event : key.pollEvents()) {
                if (event.kind() == StandardWatchEventKinds.OVERFLOW) throw new AssertionError("overflow");
                if (event.kind() == kind && expectedName.equals(event.context())) {
                    if (event.count() < 1) throw new AssertionError("empty event");
                    found = true;
                }
            }
            if (!key.reset()) throw new AssertionError("registration invalidated during delivery");
            if (found) {
                System.out.println(kind.name() + " " + expectedName);
                return;
            }
        }
        throw new AssertionError("missing " + kind.name());
    }

    public static void main(String[] args) throws Exception {
        var root = Files.createTempDirectory(Path.of(args[0]), "watch-service-");
        var file = root.resolve("config.toml");
        var cancelled = root.resolve("after-cancel.toml");
        var create = StandardWatchEventKinds.ENTRY_CREATE;
        var modify = StandardWatchEventKinds.ENTRY_MODIFY;
        var delete = StandardWatchEventKinds.ENTRY_DELETE;
        try (var watcher = root.getFileSystem().newWatchService()) {
            var key = root.register(watcher, create, modify, delete);
            if (!key.isValid() || !root.equals(key.watchable()) || watcher.poll() != null)
                throw new AssertionError("unexpected initial watch state");
            Files.createFile(file);
            await(watcher, key, create, file.getFileName());
            Files.writeString(file, "changed = true\n");
            await(watcher, key, modify, file.getFileName());
            if (!Files.readString(file).equals("changed = true\n")) throw new AssertionError("lost write");
            Files.delete(file);
            await(watcher, key, delete, file.getFileName());
            key.cancel();
            if (key.isValid() || key.reset()) throw new AssertionError("cancelled key still valid");
            Files.createFile(cancelled);
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(200);
            while (System.nanoTime() < deadline) {
                var queued = watcher.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (queued == null) break;
                for (var event : queued.pollEvents()) {
                    if (cancelled.getFileName().equals(event.context()))
                        throw new AssertionError("delivered change after cancellation");
                }
            }
            System.out.println("cancelled");
            watcher.close();
            try {
                watcher.poll();
                throw new AssertionError("closed watcher accepted poll");
            } catch (ClosedWatchServiceException expected) {
                System.out.println("closed");
            }
        } finally {
            Files.deleteIfExists(cancelled);
            Files.deleteIfExists(file);
            Files.delete(root);
        }
    }
}
