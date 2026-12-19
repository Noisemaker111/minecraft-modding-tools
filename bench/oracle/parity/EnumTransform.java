import cpw.mods.modlauncher.serviceapi.ILaunchPluginService.Phase;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import net.neoforged.fml.common.asm.enumextension.RuntimeEnumExtender;
import net.neoforged.neoforgespi.language.IModInfo;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public class EnumTransform {
    // Supply only the metadata the original loader consumes while parsing.
    static IModInfo metadata(String id) {
        return (IModInfo) Proxy.newProxyInstance(IModInfo.class.getClassLoader(),
            new Class<?>[]{IModInfo.class}, (self, method, args) -> switch (method.getName()) {
                case "getModId", "toString" -> id;
                case "hashCode" -> id.hashCode();
                case "equals" -> self == args[0];
                default -> throw new UnsupportedOperationException(method.toString());
            });
    }
    public static void main(String[] args) throws Exception {
        String owner = args[0];
        Path out = Path.of(args[1]);
        Map<IModInfo, Path> files = new LinkedHashMap<>();
        for (int i = 2; i < args.length; i++) {
            try (var jar = new JarFile(args[i])) {
                var config = new TomlParser().parse(jar.getInputStream(jar.getJarEntry("META-INF/neoforge.mods.toml")));
                List<UnmodifiableConfig> mods = config.get("mods");
                int before = files.size();
                for (var mod : mods) {
                    String path = mod.get("enumExtensions");
                    if (path == null) continue;
                    String id = mod.get("modId");
                    var dest = Files.createTempFile(Path.of("."), "extensions-", ".json");
                    try (var stream = jar.getInputStream(jar.getJarEntry(path))) {
                        Files.copy(stream, dest, StandardCopyOption.REPLACE_EXISTING);
                    }
                    files.put(metadata(id), dest);
                }
                if (before == files.size()) throw new IllegalArgumentException("missing enum extensions in "+args[i]);
            }
        }
        RuntimeEnumExtender.loadEnumPrototypes(files);
        ClassNode node = new ClassNode();
        try (var source = EnumTransform.class.getResourceAsStream("/"+owner+".class")) {
            new ClassReader(source).accept(node, 0);
        }
        var extender = new RuntimeEnumExtender();
        Type type = Type.getObjectType(owner);
        var phases = extender.handlesClass(type, false);
        int count = 0;
        for (Phase phase : phases) if (extender.processClass(phase, node, type)) count++;
        if (count != 1) throw new AssertionError("expected one transformation, got " + count);
        if (!owner.equals(node.name)) throw new AssertionError(node.name);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        Path dest = out.resolve(owner+".class");
        Files.createDirectories(dest.getParent());
        Files.write(dest, writer.toByteArray(), StandardOpenOption.CREATE_NEW);
        for (var f : node.fields) if ((f.access & Opcodes.ACC_ENUM) != 0) System.out.println("FIELD "+f.name);
    }
}
@SuppressWarnings({"unchecked","rawtypes"})
class EnumRead {
    public static void main(String[] args) throws Exception {
        var type = Class.forName(args[0].replace('/','.')).asSubclass(Enum.class);
        var values = type.getEnumConstants();
        int expected = 0;
        for (var value : values) {
            if (value.ordinal() != expected++) throw new AssertionError(value);
            if (Enum.valueOf(type,value.name()) != value) throw new AssertionError();
            System.out.println("VALUE "+value.name()+" "+value.ordinal()+" "+type.getMethod("getSerializedName").invoke(value));
        }
        if (args.length == 2) {
            try {Enum.valueOf(type,args[1]); throw new AssertionError();}
            catch (IllegalArgumentException ok) {System.out.println("ABSENT "+args[1]);}
        }
    }
}
