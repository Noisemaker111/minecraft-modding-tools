import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import javax.tools.ToolProvider;

/** Source-checkout bootstrap only; packaged installations run the precompiled jar. */
public final class Bootstrap {

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            throw new IllegalArgumentException("Bootstrap needs the harness directory");
        }
        Path harness = Path.of(args[0]).toAbsolutePath().normalize();
        Path source = harness.resolve("tools/cli");
        String cacheEnv = System.getenv("MMT_CLI_CACHE");
        Path cache = cacheEnv != null && !cacheEnv.isBlank()
            ? Path.of(cacheEnv).toAbsolutePath().normalize()
            : Path.of(System.getProperty("user.home"), ".mmt", "cli");
        Files.createDirectories(cache);
        // Self-compile Bootstrap.java once into ~/.mmt/cli/boot so later launches skip source-mode javac.
        // If Bootstrap.java changed since boot/Bootstrap.class was compiled, recompile and delegate once.
        if (!Boolean.getBoolean("mmt.bootstrap.reloaded")) {
            Path bootSrc = source.resolve("Bootstrap.java");
            if (Files.isRegularFile(bootSrc)) {
                Path bootDir = cache.resolve("boot");
                Path bootClass = bootDir.resolve("Bootstrap.class");
                Path bootStamp = bootDir.resolve("Bootstrap.sha256");
                String want = sha256(Files.readAllBytes(bootSrc));
                String have = Files.isRegularFile(bootStamp) ? Files.readString(bootStamp, StandardCharsets.UTF_8).trim() : "";
                if (!Files.isRegularFile(bootClass) || !want.equals(have)) {
                    boolean fromBoot = false;
                    var cs = Bootstrap.class.getProtectionDomain().getCodeSource();
                    if (cs != null && cs.getLocation() != null) {
                        try {
                            fromBoot = Path.of(cs.getLocation().toURI()).normalize().equals(bootDir.normalize());
                        } catch (Exception ignored) {}
                    }
                    compileBoot(bootSrc, bootDir, bootStamp, want);
                    if (fromBoot) {
                        System.setProperty("mmt.bootstrap.reloaded", "true");
                        try (var loader = new URLClassLoader(new URL[] { bootDir.toUri().toURL() }, ClassLoader.getPlatformClassLoader())) {
                            loader.loadClass("Bootstrap").getMethod("main", String[].class).invoke(null, (Object) args);
                        }
                        return;
                    }
                }
            }
        }
        List<Path> files;
        // Every folder under tools/cli: a command with many parts keeps them in a folder of its own (tools/cli/port).
        try (var stream = Files.walk(source)) {
            files = stream
                .filter(p -> p.toString().endsWith(".java") && !p.getFileName().toString().equals("Bootstrap.java"))
                .sorted()
                .toList();
        }
        var digest = MessageDigest.getInstance("SHA-256");
        for (Path file : files) {
            String rel = source.relativize(file).toString().replace('\\', '/');
            digest.update(rel.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(Files.readAllBytes(file));
            digest.update((byte) 0);
        }
        String modified = HexFormat.of().formatHex(digest.digest());
        Path output = cache.resolve(modified);
        Path stamp = output.resolve("build.stamp");
        // Fast path: already compiled by this or any other worktree — take zero locks.
        if (!Files.isRegularFile(stamp)) {
            try (
                var channel = java.nio.channels.FileChannel.open(
                    cache.resolve("build.lock"),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE
                );
                var lock = channel.lock()
            ) {
                if (!Files.isRegularFile(stamp)) {
                    Path tmp = Files.createTempDirectory(cache, modified + "-tmp-");
                    try {
                        var compiler = ToolProvider.getSystemJavaCompiler();
                        if (compiler == null) {
                            throw new IllegalStateException(
                                "A source checkout needs JDK 17 or newer. A packaged mmt.jar also runs on a JRE."
                            );
                        }
                        List<String> options = new ArrayList<>(
                            List.of("--release", "17", "-encoding", "UTF-8", "-nowarn", "-Xlint:-preview", "-XDsuppressNotes", "-d", tmp.toString())
                        );
                        files.forEach(p -> options.add(p.toString()));
                        if (compiler.run(null, System.err, System.err, options.toArray(String[]::new)) != 0) {
                            System.exit(2);
                        }
                        Files.writeString(tmp.resolve("build.stamp"), modified, StandardCharsets.UTF_8);
                        try {
                            Files.move(tmp, output, StandardCopyOption.ATOMIC_MOVE);
                        } catch (IOException raced) {
                            if (!Files.isRegularFile(stamp)) {
                                Files.move(tmp, output, StandardCopyOption.REPLACE_EXISTING);
                            }
                        }
                    } finally {
                        if (Files.exists(tmp)) {
                            deleteTree(tmp);
                        }
                    }
                }
            }
        }
        System.setProperty("mmt.home", harness.toString());
        try (
            var loader = new URLClassLoader(new URL[] { output.toUri().toURL() }, ClassLoader.getPlatformClassLoader())
        ) {
            loader
                .loadClass("Mmt")
                .getMethod("main", String[].class)
                .invoke(null, (Object) Arrays.copyOfRange(args, 1, args.length));
        }
    }

    private static void compileBoot(Path bootSrc, Path bootDir, Path bootStamp, String want) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            return;
        }
        Path parent = bootDir.getParent();
        Files.createDirectories(parent);
        try (
            var channel = java.nio.channels.FileChannel.open(
                parent.resolve("boot.lock"),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE
            );
            var lock = channel.lock()
        ) {
            String have = Files.isRegularFile(bootStamp) ? Files.readString(bootStamp, StandardCharsets.UTF_8).trim() : "";
            if (Files.isRegularFile(bootDir.resolve("Bootstrap.class")) && want.equals(have)) {
                return;
            }
            Path tmp = Files.createTempDirectory(parent, "boot-tmp-");
            try {
                int code = compiler.run(null, System.err, System.err, "--release", "17", "-encoding", "UTF-8", "-d", tmp.toString(), bootSrc.toString());
                if (code != 0) {
                    return;
                }
                Files.createDirectories(bootDir);
                try (var stream = Files.list(tmp)) {
                    for (Path f : stream.toList()) {
                        Files.move(f, bootDir.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                Files.writeString(bootStamp, want, StandardCharsets.UTF_8);
            } finally {
                if (Files.exists(tmp)) {
                    deleteTree(tmp);
                }
            }
        }
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void deleteTree(Path root) {
        try (var walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {}
    }
}
