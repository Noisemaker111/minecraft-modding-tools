import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.Arrays;

public class ChannelCalls {
    static String name(Throwable t) {
        return t.getClass().getSimpleName();
    }

    public static String created(String root) throws IOException {
        Path dir = Path.of(root, "config");
        Path file = dir.resolve("created.txt");
        StringBuilder out = new StringBuilder();
        out.append(Files.exists(file)).append(Files.notExists(file)).append(',');
        if (Files.createFile(file) != file) throw new AssertionError();
        out.append(Files.exists(file)).append(Files.notExists(file)).append(Files.isRegularFile(file));
        out.append(Files.isDirectory(file)).append(Files.size(file)).append(',');
        try { Files.createFile(file); out.append("duplicate"); }
        catch (IOException e) { out.append(name(e)); }
        try { Files.createDirectory(file); out.append(",directory"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        File io = file.toFile();
        out.append(',').append(io.exists()).append(io.isFile()).append(io.isDirectory());
        out.append(io.canRead()).append(io.mkdir()).append(io.mkdirs());
        try { Files.createFile(dir.resolve("missing").resolve("child.txt")); out.append(",created"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        try { Files.createFile(file.resolve("child.txt")); out.append(",created"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        try { Files.createFile(dir); out.append(",created"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        File other = new File(dir.toFile(), "other.txt");
        out.append(',').append(other.exists()).append(other.canRead());
        return out.toString();
    }

    public static String written(String root) throws IOException {
        Path file = Path.of(root, "config", "written.toml");
        StringBuilder out = new StringBuilder();
        Files.write(file, "first line\n".getBytes());
        out.append(Files.readString(file).length()).append(',');
        Files.write(file, "abc".getBytes());
        out.append(Files.readString(file));
        Files.write(file, "def".getBytes(), StandardOpenOption.APPEND);
        out.append(',').append(Files.readString(file));
        try (BufferedWriter w = Files.newBufferedWriter(file)) {
            w.write("caf\u00e9 \u03bb\n");
            w.write("second");
        }
        try (BufferedReader r = Files.newBufferedReader(file)) {
            out.append(',').append(r.readLine()).append('|').append(r.readLine()).append('|').append(r.readLine());
        }
        out.append(',').append(Files.size(file));
        try (OutputStream o = Files.newOutputStream(file, StandardOpenOption.WRITE,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            o.write('Z');
            o.write(new byte[] {1, 2, 3}, 1, 2);
        }
        out.append(',').append(Arrays.toString(Files.readAllBytes(file)));
        try (InputStream in = Files.newInputStream(file)) {
            out.append(',').append(in.available()).append(in.read()).append(in.skip(1));
            out.append(in.read()).append(in.read());
        }
        try { Files.newOutputStream(file, StandardOpenOption.READ); out.append(",opened"); }
        catch (IllegalArgumentException e) { out.append(',').append(name(e)); }
        try { Files.write(Path.of(root, "config", "none", "x.txt"), new byte[1]); out.append(",written"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        try { Files.readString(Path.of(root, "config", "absent.txt")); out.append(",read"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        try { Files.write(Path.of(root, "config"), new byte[1]); out.append(",written"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        try { Files.readString(Path.of(root, "config")); out.append(",read"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        return out.toString();
    }

    public static String seeked(String root) throws IOException {
        Path file = Path.of(root, "config", "seek.bin");
        StringBuilder out = new StringBuilder();
        SeekableByteChannel ch = Files.newByteChannel(file, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE, StandardOpenOption.READ);
        out.append(ch.write(ByteBuffer.wrap(new byte[] {1, 2, 3, 4, 5})));
        out.append(ch.position()).append(ch.size());
        ch.position(8);
        ch.write(ByteBuffer.wrap(new byte[] {9}));
        out.append(',').append(ch.size()).append(ch.position());
        ch.position(1);
        ByteBuffer buf = ByteBuffer.allocate(4);
        out.append(',').append(ch.read(buf)).append(Arrays.toString(buf.array())).append(buf.position());
        ch.truncate(3);
        out.append(',').append(ch.size()).append(ch.position());
        ch.truncate(10);
        out.append(ch.size());
        ch.position(7);
        ch.truncate(5);
        out.append(ch.position());
        out.append(',').append(ch.read(ByteBuffer.allocate(0)));
        ch.position(20);
        out.append(ch.read(ByteBuffer.allocate(2)));
        ByteBuffer slice = ByteBuffer.wrap(new byte[] {7, 8, 9, 10}, 1, 2);
        ch.position(0);
        out.append(ch.write(slice)).append(slice.position()).append(ch.position());
        try { ch.position(-1); out.append(",moved"); }
        catch (IllegalArgumentException e) { out.append(',').append(name(e)); }
        try { ch.truncate(-1); out.append(",truncated"); }
        catch (IllegalArgumentException e) { out.append(',').append(name(e)); }
        try { ch.read(ByteBuffer.allocate(1).asReadOnlyBuffer()); out.append(",read"); }
        catch (IllegalArgumentException e) { out.append(',').append(name(e)); }
        out.append(',').append(ch.isOpen());
        ch.close();
        ch.close();
        out.append(ch.isOpen());
        try { ch.size(); out.append(",size"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        try { ch.write(ByteBuffer.allocate(1)); out.append(",write"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        try { ch.position(); out.append(",position"); }
        catch (IOException e) { out.append(',').append(name(e)); }
        try (SeekableByteChannel reader = Files.newByteChannel(file)) {
            ByteBuffer all = ByteBuffer.allocate(8);
            out.append(';').append(reader.read(all)).append(Arrays.toString(all.array()));
            try { reader.write(ByteBuffer.allocate(1)); out.append(",write"); }
            catch (RuntimeException e) { out.append(',').append(name(e)); }
            try { reader.truncate(1); out.append(",truncated"); }
            catch (RuntimeException e) { out.append(',').append(name(e)); }
        }
        try (SeekableByteChannel appender = Files.newByteChannel(file, StandardOpenOption.APPEND)) {
            out.append(';').append(appender.position());
            appender.position(1);
            appender.write(ByteBuffer.wrap(new byte[] {6}));
            out.append(appender.position()).append(appender.size());
            try { appender.read(ByteBuffer.allocate(1)); out.append(",read"); }
            catch (RuntimeException e) { out.append(',').append(name(e)); }
        }
        try (SeekableByteChannel reader = Files.newByteChannel(file, StandardOpenOption.READ)) {
            ByteBuffer all = ByteBuffer.allocate(8);
            reader.read(all);
            out.append(',').append(Arrays.toString(all.array()));
        }
        Object[][] opens = {
            {file, new OpenOption[] {StandardOpenOption.READ, StandardOpenOption.APPEND}},
            {file, new OpenOption[] {StandardOpenOption.APPEND, StandardOpenOption.TRUNCATE_EXISTING}},
            {file, new OpenOption[] {StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE}},
            {file.resolveSibling("ro.txt"), new OpenOption[] {StandardOpenOption.CREATE, StandardOpenOption.READ}},
            {file.resolveSibling("w.txt"), new OpenOption[] {StandardOpenOption.WRITE}},
            {file.getParent(), new OpenOption[] {}},
            {file.getParent(), new OpenOption[] {StandardOpenOption.CREATE, StandardOpenOption.WRITE}},
            {file.getParent(), new OpenOption[] {StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE}},
        };
        out.append(';');
        for (Object[] open : opens) {
            try (SeekableByteChannel c = Files.newByteChannel((Path) open[0], (OpenOption[]) open[1])) {
                out.append("open ");
            } catch (IOException | RuntimeException e) {
                out.append(name(e)).append(' ');
            }
        }
        out.append(Files.exists(file.resolveSibling("ro.txt"))).append(Files.exists(file.resolveSibling("w.txt")));
        return out.toString();
    }

    // Test the same constructor both directly and through a method reference
    // after loading the platform class. "Aa" and "BB" collide in String.hashCode.
    public static String ordered(String root) throws IOException {
        java.util.function.Supplier<java.util.HashMap<String, String>> factory = java.util.HashMap::new;
        StringBuilder out = new StringBuilder();
        for (var map : java.util.List.of(new java.util.HashMap<String, String>(),
                factory.get(), new java.util.LinkedHashMap<String, String>())) {
            map.put("z", "one");
            map.put("Aa", "two");
            map.put("BB", "three");
            map.put("a", "four");
            map.put("BB", "five");
            map.remove("Aa");
            map.put("Aa", "six");
            for (String key : map.keySet()) out.append(key);
            for (String value : map.values()) out.append(value);
            out.append('|');
            map.clear();
            map.put("q", "written");
            for (var entry : map.entrySet()) out.append(entry.getValue());
        }
        var path = Path.of(root, "config", "keys.txt");
        Files.writeString(path, out.toString());
        return Files.readString(path);
    }

    public static void main(String[] args) {
        for (String method : new String[] {"created", "written", "seeked", "ordered"}) {
            String result;
            try {
                result = (String) ChannelCalls.class.getMethod(method, String.class).invoke(null, args[0]);
            } catch (ReflectiveOperationException e) {
                result = "!" + name(e.getCause() == null ? e : e.getCause());
            }
            System.out.println(method + "\t" + result.replace("\\", "\\\\").replace("\r", "\\r").replace("\n", "\\n"));
        }
    }
}
