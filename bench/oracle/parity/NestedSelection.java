import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Optional;
import java.util.zip.ZipFile;
import net.neoforged.jarjar.selection.JarSelector;

/** Run the loader's own version selector without loading code from the pack. */
public final class NestedSelection {
    private record Source(Path file, String chain, String hash) {}

    private static String hash(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new AssertionError(ex);
        }
    }

    private static Optional<byte[]> read(Source source, Path name) {
        // Only look up entries. Never interpret a metadata path as a host path.
        try (var archive = new ZipFile(source.file().toFile())) {
            var entry = archive.getEntry(name.toString().replace('\\', '/'));
            if (entry == null) return Optional.empty();
            if (entry.isDirectory() || entry.getSize() < 0 || entry.getSize() > 256L * 1024 * 1024)
                throw new IOException("Invalid nested entry size");
            try (var stream = archive.getInputStream(entry)) {
                var data = stream.readNBytes((int)entry.getSize() + 1);
                if (data.length != entry.getSize()) throw new IOException("Nested size mismatch");
                return Optional.of(data);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Optional<InputStream> resource(Source parent, Path entry) {
        return read(parent, entry).map(ByteArrayInputStream::new);
    }

    public static void main(String[] args) throws IOException {
        var roots = new ArrayList<Source>();
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            String[] fields = line.split("\t", 3);
            var file = Path.of(fields[2]);
            if (!hash(Files.readAllBytes(file)).equals(fields[1]))
                throw new IOException("Changed archive " + fields[0]);
            roots.add(new Source(file, fields[0], fields[1]));
        }
        if (roots.isEmpty()) throw new IOException("Empty input manifest");
        var out = Files.createDirectory(Path.of(args[1]));
        var selected = JarSelector.detectAndSelect(roots, NestedSelection::resource,
            (parent, entry) -> read(parent, entry).map(bytes -> {
                var digest = hash(bytes);
                Path child = out.resolve(digest + ".jar");
                try {
                    if (!Files.exists(child)) Files.write(child, bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return new Source(child, parent.chain() + "!/" + entry.toString().replace('\\', '/'), digest);
            }), Source::chain, errors -> new IllegalStateException(errors.toString()));
        var rows = new ArrayList<String>();
        for (var source : selected) {
            if (!source.file().getParent().equals(out)) throw new IOException("Unexpected root selection");
            if (source.chain().matches("(?s).*[\\t\\n\\r].*")) throw new IOException("Invalid chain");
            rows.add(source.hash() + "\t" + source.chain());
        }
        Files.write(out.resolve("selected.tsv"), rows);
        System.out.println("Sources " + roots.size() + ", selected " + rows.size());
    }
}
