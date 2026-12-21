import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Predicate;
import java.util.zip.*;

/**
 * A release publishes only the files it tested: ReleaseFilesTest ASSETS TESTED.sha256
 *
 * ASSETS is the folder the release uploads. TESTED lists "SHA-256  name" for each file a check ran on: the mmt.jar the
 * jar job self-tested (and the desktop job embedded), each desktop binary its empty-folder check ran, and the ZIP the
 * acceptance test read. Every file in ASSETS must be one of those with that hash, the ZIP's mmt.jar and desktop apps must
 * be those files, each desktop app must carry the published jar, and each .sha256 beside a file must hold its hash. It
 * prints the tested and would-publish hashes side by side.
 *
 * ReleaseFilesTest --self-test SCRATCH proves it passes a release of the tested files and fails the release job that
 * built mmt.jar a second time (0.2.0's mmt-0.2.0.jar and its ZIP's jar were not the jar inside mmt-desktop.exe).
 */
public final class ReleaseFilesTest {

    static final List<String> IN_ZIP = List.of("mmt.jar", "mmt-desktop.exe", "mmt-desktop-linux");
    static final List<String> DESKTOP = List.of("mmt-desktop.exe", "mmt-desktop-linux");

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("--self-test")) {
            selfTest(Path.of(args[1]).toAbsolutePath());
            return;
        }
        if (args.length != 2) {
            System.err.println("usage: ReleaseFilesTest ASSETS TESTED.sha256 | ReleaseFilesTest --self-test SCRATCH");
            System.exit(2);
        }
        List<String> problems = problems(Path.of(args[0]), Path.of(args[1]), System.out);
        for (String problem : problems) System.out.println("FAIL " + problem);
        if (!problems.isEmpty()) System.exit(1);
        System.out.println("PASS every file the release publishes is the file that was tested");
    }

    static List<String> problems(Path assets, Path testedList, PrintStream table) throws IOException {
        Map<String, String> tested = readTested(testedList);
        Map<String, byte[]> files = new TreeMap<>();
        try (var list = Files.list(assets)) {
            for (Path p : list.filter(Files::isRegularFile).toList()) files.put(p.getFileName().toString(), Files.readAllBytes(p));
        }
        List<String> problems = new ArrayList<>();
        table.printf("%-44s %-64s  %s%n", "file", "tested sha256", "would-publish sha256");
        for (var file : files.entrySet()) {
            String name = file.getKey();
            if (name.endsWith(".sha256")) continue;
            String publish = sha256(file.getValue());
            String want = tested.get(name);
            row(table, name, want, publish);
            if (want == null) problems.add(name + " would be published, but no check ran on it");
            else if (!want.equals(publish)) problems.add(name + " is not the file that was tested");
        }
        for (String name : tested.keySet()) if (!files.containsKey(name)) problems.add(name + " was tested but is not in the release");
        String jar = only(files.keySet(), n -> n.endsWith(".jar"), "jar", problems);
        String zip = only(files.keySet(), n -> n.endsWith(".zip"), "ZIP", problems);
        if (zip != null) {
            Map<String, byte[]> entries = zipEntries(files.get(zip));
            for (String inside : IN_ZIP) {
                String published = inside.equals("mmt.jar") ? jar : inside;
                String want = published == null ? null : tested.get(published);
                byte[] bytes = entries.get(inside);
                String has = bytes == null ? "(missing)" : sha256(bytes);
                row(table, zip + "!/" + inside, want, has);
                if (bytes == null) problems.add(zip + " has no " + inside);
                else if (want == null || !want.equals(has)) problems.add(zip + "!/" + inside + " is not the tested " + published);
            }
        }
        if (jar != null) {
            for (String desktop : DESKTOP) {
                if (!files.containsKey(desktop)) continue;
                boolean carries = contains(files.get(desktop), files.get(jar));
                table.printf("%-44s %s%n", desktop + " carries " + jar, carries ? "yes, byte for byte" : "NO");
                if (!carries) problems.add(desktop + " does not carry " + jar + ": the jar it embeds is another build");
            }
        }
        for (var file : files.entrySet()) {
            String name = file.getKey();
            if (!name.endsWith(".sha256")) continue;
            String of = name.substring(0, name.length() - ".sha256".length());
            String text = new String(file.getValue(), StandardCharsets.UTF_8).strip();
            byte[] beside = files.get(of);
            if (beside == null) problems.add(name + " has no " + of + " beside it");
            else if (!text.equals(sha256(beside) + "  " + of)) problems.add(name + " does not hold the hash of " + of);
        }
        return problems;
    }

    static void row(PrintStream table, String name, String tested, String publish) {
        String mark = tested != null && tested.equals(publish) ? "" : "   <- DIFFERENT";
        table.printf("%-44s %-64s  %s%s%n", name, tested == null ? "(not tested)" : tested, publish, mark);
    }

    static String only(Set<String> names, Predicate<String> kind, String what, List<String> problems) {
        List<String> found = names.stream().filter(kind).toList();
        if (found.size() == 1) return found.get(0);
        problems.add("the release has " + found.size() + " " + what + " files, not 1: " + found);
        return null;
    }

    static Map<String, String> readTested(Path list) throws IOException {
        Map<String, String> tested = new TreeMap<>();
        for (String line : Files.readAllLines(list)) {
            String text = line.strip();
            if (text.isEmpty()) continue;
            int gap = text.indexOf("  ");
            if (gap != 64) throw new IOException(list + ": expected \"SHA-256  name\", got \"" + text + "\"");
            tested.put(text.substring(66).replaceFirst("^\\*", ""), text.substring(0, 64).toLowerCase(Locale.ROOT));
        }
        return tested;
    }

    static Map<String, byte[]> zipEntries(byte[] zip) throws IOException {
        Map<String, byte[]> entries = new TreeMap<>();
        try (var in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry; (entry = in.getNextEntry()) != null;) entries.put(entry.getName(), in.readAllBytes());
        }
        return entries;
    }

    static boolean contains(byte[] haystack, byte[] needle) {
        if (needle.length == 0) return true;
        for (int at = 0; at + needle.length <= haystack.length; at++) {
            if (haystack[at] != needle[0]) continue;
            if (Arrays.equals(haystack, at, at + needle.length, needle, 0, needle.length)) return true;
        }
        return false;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // ---------- self-test ----------

    static void selfTest(Path scratch) throws Exception {
        Files.createDirectories(scratch);
        Path root = Files.createTempDirectory(scratch, "release-files-");
        Random random = new Random(71);
        byte[] jar = noise(random, "PK", 6000);
        byte[] exe = join(noise(random, "MZ", 4000), jar, noise(random, "", 3000));
        byte[] linux = join(noise(random, "\u007fELF", 4000), jar, noise(random, "", 3000));
        expect(release(root.resolve("tested"), jar, exe, linux, jar, false), List.of(), "a release of the tested files passes");
        // The 0.2.0 release job: package compiled mmt.jar again, so the published jar and the ZIP's jar were a second
        // build (same size, other bytes) while the desktop apps carried the self-tested one.
        byte[] rebuilt = jar.clone();
        rebuilt[200] ^= 1;
        expect(
            release(root.resolve("rebuilt"), jar, exe, linux, rebuilt, false),
            List.of("mmt-0.2.0.jar is not the file", "!/mmt.jar is not the tested", "mmt-desktop.exe does not carry", "mmt-desktop-linux does not carry"),
            "a release job that builds mmt.jar again fails"
        );
        expect(release(root.resolve("extra"), jar, exe, linux, jar, true), List.of("no check ran on it"), "a file no check ran on fails");
        delete(root);
    }

    static Path release(Path dir, byte[] testedJar, byte[] exe, byte[] linux, byte[] publishedJar, boolean extra) throws IOException {
        Path assets = Files.createDirectories(dir.resolve("assets"));
        var zipBytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(zipBytes)) {
            for (var entry : Map.of("mmt.jar", publishedJar, "mmt-desktop.exe", exe, "mmt-desktop-linux", linux).entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        Map<String, byte[]> published = new TreeMap<>(Map.of(
            "mmt-0.2.0.jar", publishedJar,
            "mmt-desktop.exe", exe,
            "mmt-desktop-linux", linux,
            "mmt-0.2.0-portable.zip", zipBytes.toByteArray()
        ));
        if (extra) published.put("notes.txt", "built after the checks".getBytes(StandardCharsets.UTF_8));
        StringBuilder tested = new StringBuilder();
        for (var file : published.entrySet()) {
            Files.write(assets.resolve(file.getKey()), file.getValue());
            Files.writeString(assets.resolve(file.getKey() + ".sha256"), sha256(file.getValue()) + "  " + file.getKey() + "\n");
            byte[] ran = file.getKey().endsWith(".jar") ? testedJar : file.getValue();
            if (!file.getKey().equals("notes.txt")) tested.append(sha256(ran)).append("  ").append(file.getKey()).append('\n');
        }
        Files.writeString(dir.resolve("tested.sha256"), tested);
        return dir;
    }

    static void expect(Path dir, List<String> wanted, String message) throws IOException {
        List<String> problems = problems(dir.resolve("assets"), dir.resolve("tested.sha256"), new PrintStream(OutputStream.nullOutputStream()));
        boolean okay = wanted.isEmpty()
            ? problems.isEmpty()
            : wanted.stream().allMatch(w -> problems.stream().anyMatch(p -> p.contains(w)));
        if (!okay) throw new AssertionError(message + ": got " + problems);
        System.out.println("PASS " + message);
    }

    static byte[] noise(Random random, String head, int length) {
        byte[] bytes = new byte[length];
        random.nextBytes(bytes);
        byte[] start = head.getBytes(StandardCharsets.ISO_8859_1);
        System.arraycopy(start, 0, bytes, 0, start.length);
        return bytes;
    }

    static byte[] join(byte[]... parts) {
        var out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }

    /** Best effort, like PackageAcceptanceTest: a file Windows still holds open stays behind. */
    static void delete(Path folder) {
        try (var paths = Files.walk(folder)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) p.toFile().delete();
        } catch (IOException | UncheckedIOException gone) {
            System.err.println("could not delete " + folder + ": " + gone);
        }
    }
}
