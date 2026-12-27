import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

/**
 * server-check merge gate: each pinned plugin in bench/server-plugins/manifest.json with a serverCheck entry is cloned
 * fresh and its scenario must pass through the packaged command on a real Paper server with the bot, with every expect
 * line passing, then each break made on purpose must fail at the step the manifest names. Beside it, on a second clone,
 * the bot's own scenario (tools/tests/server-check-bot.scenario) must pass with its secret from .mmt/secrets.properties,
 * leave that secret nowhere in receipts, logs or server files, and fail with "needs secret" without it.
 * Usage: java ServerCheckFixtures.java <checkout> <mmt.jar>
 */
public final class ServerCheckFixtures {

    record Run(int exit, String output, double seconds) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException(
            "Usage: java ServerCheckFixtures.java <checkout> <mmt.jar>"
        );
        Path home = Path.of(args[0]).toRealPath(), jar = Path.of(args[1]).toAbsolutePath().normalize();
        if (!Files.isRegularFile(jar)) throw new IOException("Missing package: " + jar);
        @SuppressWarnings("unchecked")
        List<Object> plugins = (List<Object>) ((Map<String, Object>) new Parser(
                Files.readString(home.resolve("bench/server-plugins/manifest.json"))
            ).value()).get("plugins");
        int checked = 0;
        Path runs = home.resolve(".runs");
        Files.createDirectories(runs);
        for (Object item : plugins) {
            @SuppressWarnings("unchecked")
            Map<String, Object> plugin = (Map<String, Object>) item;
            @SuppressWarnings("unchecked")
            Map<String, Object> check = (Map<String, Object>) plugin.get("serverCheck");
            if (check == null) continue;
            // Two servers side by side, each on its own clone (mmt locks a project).
            var bot = CompletableFuture.runAsync(() -> {
                try {
                    bot(home, jar, clone(home, runs, plugin), plugin.get("id").toString());
                } catch (Exception e) {
                    throw new CompletionException(e);
                }
            });
            scenario(home, jar, clone(home, runs, plugin), plugin.get("id").toString(), check);
            bot.join();
            checked++;
        }
        if (checked == 0) throw new AssertionError(
            "bench/server-plugins/manifest.json has no plugin with a serverCheck entry"
        );
        System.out.println("PASS server-check fixtures");
    }

    static Path clone(Path home, Path runs, Map<String, Object> plugin) throws Exception {
        String id = plugin.get("id").toString();
        Path root = Files.createTempDirectory(runs, "server-check-" + id + "-").resolve(id);
        require(
            process(
                List.of("git", "clone", "--quiet", plugin.get("repo").toString(), root.toString()),
                home,
                Map.of(),
                5
            ),
            "git clone"
        );
        require(
            process(
                List.of("git", "-C", root.toString(), "checkout", "--quiet", plugin.get("commit").toString()),
                home,
                Map.of(),
                2
            ),
            "git checkout"
        );
        return root;
    }

    static void scenario(Path home, Path jar, Path root, String id, Map<String, Object> check) throws Exception {
        Path scenario = home.resolve(check.get("scenario").toString());
        long expects = Files.readAllLines(scenario).stream().filter(l -> l.strip().startsWith("expect-")).count();

        Run run = mmt(home, jar, root, Map.of(), "server-check", "--file", scenario.toString());
        long passed = count(run.output(), "\"status\":\"pass\"");
        if (
            run.exit() != 0 || !run.output().contains("server-check passed") || passed != expects
        ) throw new AssertionError(
            id +
            " server-check: expected exit 0 and all " +
            expects +
            " expect lines passing; got exit " +
            run.exit() +
            ", " +
            passed +
            " passing\n" +
            run.output()
        );
        System.out.printf(
            Locale.ROOT,
            "PASS %s server-check, fresh world: %d expect lines in %.1fs (%s)%n",
            id,
            expects,
            run.seconds(),
            times(run.output())
        );

        // Each break made on purpose in a throwaway copy must fail at the step the manifest names.
        Path copy = Files.createTempDirectory(root.getParent(), id + "-broken-").resolve(id);
        copyTree(root, copy);
        for (Object b : (List<?>) check.get("breaks")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> brk = (Map<String, Object>) b;
            Path file = copy.resolve(brk.get("file").toString());
            String original = Files.readString(file, StandardCharsets.UTF_8), find = brk.get("find").toString();
            int at = original.indexOf(find);
            if (at < 0 || original.indexOf(find, at + 1) >= 0) throw new AssertionError(
                id + " break \"" + brk.get("name") + "\": expected exactly one " + find + " in " + file
            );
            Files.writeString(
                file,
                original.replace(find, brk.get("replace").toString()),
                StandardCharsets.UTF_8
            );
            Run broken = mmt(home, jar, copy, Map.of(), "server-check", "--file", scenario.toString());
            String failsAt = brk.get("failsAt").toString();
            String failed = failedStep(broken.output());
            if (broken.exit() != 1 || failed == null || !failed.contains(failsAt)) throw new AssertionError(
                id +
                " break \"" +
                brk.get("name") +
                "\": expected exit 1 failing at " +
                failsAt +
                "; got exit " +
                broken.exit() +
                ", failing step " +
                failed +
                "\n" +
                broken.output()
            );
            System.out.printf(
                Locale.ROOT,
                "PASS %s break \"%s\" fails at: %s (%.1fs)%n",
                id,
                brk.get("name"),
                failed,
                broken.seconds()
            );
            Files.writeString(file, original, StandardCharsets.UTF_8);
        }
    }

    static void bot(Path home, Path jar, Path root, String id) throws Exception {
        // The bot itself, with a secret from the gitignored secrets file; then without it.
        Path bot = home.resolve("tools/tests/server-check-bot.scenario");
        long botExpects = Files.readAllLines(bot).stream().filter(l -> l.strip().startsWith("expect-")).count();
        String secret = "mmt-" + UUID.randomUUID();
        Path secrets = root.resolve(".mmt/secrets.properties");
        Files.createDirectories(secrets.getParent());
        Files.writeString(secrets, "BOT_SECRET=" + secret + "\n");
        Run withSecret = mmt(home, jar, root, Map.of(), "server-check", "--file", bot.toString());
        if (
            withSecret.exit() != 0 || count(withSecret.output(), "\"status\":\"pass\"") != botExpects
        ) throw new AssertionError(
            id +
            " bot scenario: expected all " +
            botExpects +
            " expect lines passing; got exit " +
            withSecret.exit() +
            "\n" +
            withSecret.output()
        );
        if (withSecret.output().contains(secret)) throw new AssertionError(
            "The secret was printed by server-check:\n" + withSecret.output()
        );
        List<Path> leaks = new ArrayList<>();
        for (Path dir : List.of(root.resolve(".runs"), root.resolve(".mmt"))) if (
            Files.isDirectory(dir)
        ) try (var walk = Files.walk(dir)) {
            for (Path f : walk.filter(Files::isRegularFile).filter(f -> !f.equals(secrets)).toList()) if (
                new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1).contains(secret)
            ) leaks.add(f);
        }
        if (!leaks.isEmpty()) throw new AssertionError("The secret was written in clear to: " + leaks);
        System.out.printf(
            Locale.ROOT,
            "PASS %s bot scenario: %d expect lines in %.1fs, secret masked in every receipt, log and server file%n",
            id,
            botExpects,
            withSecret.seconds()
        );
        Path negativeRcon = home.resolve("tools/tests/server-check-negative-rcon.scenario");
        Run forbidden = mmt(home, jar, root, Map.of(), "server-check", "--file", negativeRcon.toString());
        if (
            forbidden.exit() != 1 ||
            !"expect-no-rcon list ~players online~ for 0s".equals(failedStep(forbidden.output()))
        ) throw new AssertionError(
            "expect-no-rcon must reject a matching RCON response: " + forbidden.output()
        );
        System.out.println("PASS expect-no-rcon rejects a matching response");
        Path externalFailure = home.resolve("tools/tests/server-check-external-failure.scenario");
        Run external = mmt(
            home,
            jar,
            root,
            Map.of(),
            "server-check",
            "--file",
            externalFailure.toString()
        );
        if (
            external.exit() != 1 || !external.output().contains("External test exit 1")
        ) throw new AssertionError(
            "A failing external test must not pass even with matching output: " + external.output()
        );
        System.out.println("PASS external test rejects a nonzero exit despite matching output");
        Files.delete(secrets);
        Run without = mmt(home, jar, root, Map.of(), "server-check", "--file", bot.toString());
        if (
            without.exit() != 1 ||
            !without.output().contains("needs secret BOT_SECRET") ||
            without.output().contains("\"status\":\"pass\"")
        ) throw new AssertionError(
            id +
            " bot scenario without its secret: expected exit 1 with \"needs secret BOT_SECRET\" and nothing run; got exit " +
            without.exit() +
            "\n" +
            without.output()
        );
        System.out.printf(
            Locale.ROOT,
            "PASS %s bot scenario without BOT_SECRET fails: needs secret BOT_SECRET (%.1fs)%n",
            id,
            without.seconds()
        );
    }

    static long count(String text, String needle) {
        long n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) n++;
        return n;
    }

    /** The step text of the first failing step in the JSON receipt printed by --json. */
    static String failedStep(String output) {
        int at = output.indexOf("\"status\":\"fail\"");
        if (at < 0) return null;
        int step = output.lastIndexOf("\"step\":\"", at);
        if (step < 0) return null;
        int end = output.indexOf("\",\"", step + 8);
        return output.substring(step + 8, end < 0 ? at : end).replace("\\\\", "\\");
    }

    static String times(String output) {
        int at = output.indexOf("Times: ");
        if (at < 0) return "";
        int end = output.indexOf('.', output.indexOf("scenario", at));
        return output.substring(at + 7, end < 0 ? Math.min(output.length(), at + 80) : end);
    }

    static void copyTree(Path from, Path to) throws IOException {
        try (var walk = Files.walk(from)) {
            for (Path p : walk.toList()) {
                Path rel = from.relativize(p);
                if (
                    rel.getNameCount() > 0 &&
                    Set.of(".git", ".gradle", "build", ".mmt", ".runs").contains(rel.getName(0).toString())
                ) continue;
                Path target = to.resolve(rel.toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target, StandardCopyOption.COPY_ATTRIBUTES);
            }
        }
    }

    static Run mmt(Path home, Path jar, Path root, Map<String, String> env, String... args) throws Exception {
        String java = Path.of(
            System.getProperty("java.home"),
            "bin",
            System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows") ? "java.exe" : "java"
        ).toString();
        List<String> command = new ArrayList<>(List.of(java, "-Dmmt.home=" + home, "-jar", jar.toString()));
        command.addAll(List.of(args));
        command.addAll(List.of("--root", root.toString(), "--json"));
        return process(command, home, env, 10);
    }

    static Run process(List<String> command, Path directory, Map<String, String> env, int minutes) throws Exception {
        Path output = Files.createTempFile("mmt-server-check-", ".log");
        long start = System.nanoTime();
        ProcessBuilder builder = new ProcessBuilder(command)
            .directory(directory.toFile())
            .redirectErrorStream(true)
            .redirectOutput(output.toFile());
        builder.environment().remove("BOT_SECRET");
        builder.environment().putAll(env);
        Process process = builder.start();
        if (!process.waitFor(Duration.ofMinutes(minutes).toMillis(), TimeUnit.MILLISECONDS)) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
            throw new AssertionError("Timed out after " + minutes + " min: " + String.join(" ", command));
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        String text = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
        Files.deleteIfExists(output);
        return new Run(process.exitValue(), text, seconds);
    }

    static Run require(Run run, String what) throws IOException {
        if (run.exit() != 0) throw new IOException(what + " failed with exit " + run.exit() + "\n" + run.output());
        return run;
    }

    /** A small JSON reader for the manifest, so this file runs on its own with java ServerCheckFixtures.java. */
    static final class Parser {

        final String s;
        int i;

        Parser(String s) {
            this.s = s;
        }

        Object value() {
            skip();
            char c = s.charAt(i);
            if (c == '{') {
                i++;
                Map<String, Object> m = new LinkedHashMap<>();
                skip();
                if (s.charAt(i) == '}') {
                    i++;
                    return m;
                }
                while (true) {
                    skip();
                    String k = string();
                    skip();
                    i++;
                    m.put(k, value());
                    skip();
                    if (s.charAt(i++) == '}') return m;
                }
            }
            if (c == '[') {
                i++;
                List<Object> l = new ArrayList<>();
                skip();
                if (s.charAt(i) == ']') {
                    i++;
                    return l;
                }
                while (true) {
                    l.add(value());
                    skip();
                    if (s.charAt(i++) == ']') return l;
                }
            }
            if (c == '"') return string();
            int start = i;
            while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
            String word = s.substring(start, i);
            return switch (word) {
                case "true" -> true;
                case "false" -> false;
                case "null" -> null;
                default -> Double.parseDouble(word);
            };
        }

        String string() {
            StringBuilder b = new StringBuilder();
            i++;
            while (s.charAt(i) != '"') {
                char c = s.charAt(i++);
                if (c != '\\') {
                    b.append(c);
                    continue;
                }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case 'r' -> b.append('\r');
                    case 'u' -> {
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                    }
                    default -> b.append(e);
                }
            }
            i++;
            return b.toString();
        }

        void skip() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }
    }
}
