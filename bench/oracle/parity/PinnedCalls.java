import java.nio.file.*;
import com.yungnickyoung.minecraft.yungsapi.io.JSON;
import terrablender.config.TerraBlenderConfig;

public class PinnedCalls {
    static String failure(Throwable t) {
        String text = t.getClass().getSimpleName();
        return t.getCause() == null ? text : text + "<" + t.getCause().getClass().getSimpleName();
    }

    // TerraBlender's static initializer builds this config from the config folder.
    public static String terrablender(String root) throws Exception {
        Path path = Path.of(root, "config", "terrablender.toml");
        new TerraBlenderConfig(path);
        String first = Files.readString(path);
        Files.writeString(path, "#edited\n");
        new TerraBlenderConfig(path);
        String second = Files.readString(path);
        Path blocked = Path.of(root, "config", "blocked.toml");
        Files.createDirectory(blocked);
        String control;
        try { new TerraBlenderConfig(blocked); control = "constructed"; }
        catch (RuntimeException e) { control = failure(e); }
        return first.length() + "|" + first.equals(second) + "|" + control + "|" + second;
    }

    // YUNG's mods write and read their JSON configuration through this class.
    public static String yungs(String root) throws Exception {
        Path path = Path.of(root, "config", "yungs.json");
        JSON.createJsonFileFromObject(path, "caf\u00e9 \u03bb long value");
        String first = JSON.loadObjectFromJsonFile(path, String.class);
        JSON.createJsonFileFromObject(path, "short");
        String second = JSON.loadObjectFromJsonFile(path, String.class);
        String control;
        try { JSON.createJsonFileFromObject(Path.of(root, "config", "none", "x.json"), "x"); control = "written"; }
        catch (Exception e) { control = failure(e); }
        return first + "|" + second + "|" + Files.size(path) + "|" + Files.readString(path) + "|" + control;
    }

    public static void main(String[] args) {
        for (String method : new String[] {"terrablender", "yungs"}) {
            String result;
            try {
                result = (String) PinnedCalls.class.getMethod(method, String.class).invoke(null, args[0]);
            } catch (ReflectiveOperationException e) {
                result = "!" + failure(e.getCause() == null ? e : e.getCause());
            }
            System.out.println(method + "\t" + result.replace("\\", "\\\\").replace("\r", "\\r").replace("\n", "\\n"));
        }
    }
}
