import java.io.*;
import java.lang.classfile.*;
import java.nio.file.*;

public final class GameSurfaceTest {
    static class Parent {
        int count;
        int apply(int x) { return count += x; }
    }

    static final class Child extends Parent {
        long apply(long x) { return x * 2; }
        int step() { return apply(3) + count; }
    }

    static ClassModel model(Class<?> type) throws IOException {
        try (var input = type.getResourceAsStream("/" + type.getName() + ".class")) {
            return ClassFile.of().parse(input.readAllBytes());
        }
    }

    public static void main(String[] args) throws Exception {
        var surface = new GameSurface("-");
        var parent = model(Parent.class);
        var child = model(Child.class);
        surface.names.classes.put(Parent.class.getName(), "mapped/Parent");
        surface.names.methods.put(Parent.class.getName() + ".apply(I)I", "increment");
        surface.index(child);
        surface.index(parent);
        var declarations = new StringWriter();
        var edges = new StringWriter();
        surface.scan(child, declarations, edges);
        surface.scan(parent, declarations, edges);
        String calls = edges.toString();
        if (!calls.contains("mapped/Parent.increment:(I)I") || !calls.contains("mapped/Parent.count:I"))
            throw new AssertionError(calls);
        if (!declarations.toString().contains("GameSurfaceTest$Child\tapply\t(J)J"))
            throw new AssertionError("overload lost");
        if (!surface.target(Child.class.getName(), "apply", "(J)J").endsWith("Child.apply:(J)J"))
            throw new AssertionError("wrong overload");
        try {
            surface.scan(child, declarations, edges);
            throw new AssertionError("duplicate class accepted");
        } catch (IOException expected) {
            if (!expected.getMessage().startsWith("Duplicate declaration")) throw expected;
        }
    }
}
