import com.mojang.serialization.*;
import net.minecraft.util.ExtraCodecs;
public class IdCalls {
    static int writes;
    static int to(String name) {
        writes++;
        if (name.equals("throw")) throw new IllegalArgumentException();
        return name.equals("blue") ? 37 : -1;
    }
    static String from(int id) {
        writes++;
        return id == 37 ? "blue" : null;
    }
    static int checkIndex() {
        var names = new java.util.ArrayList<String>();
        for (String name : new String[]{"red","blue","a","b","c","d","red"}) names.add(name);
        var small = net.minecraft.Util.createIndexLookup(names);
        if (small.applyAsInt("red") != 0 || small.applyAsInt("missing") != -1) return -10;
        names.add("blue");
        var large = net.minecraft.Util.createIndexLookup(names);
        names.set(0, "green");
        if (small.applyAsInt("red") != 6 || small.applyAsInt("green") != 0) return -11;
        if (large.applyAsInt("blue") != 7 || large.applyAsInt("red") != 6 ||
            large.applyAsInt("green") != -1) return -12;
        return 1;
    }
    public static int test() {
        int lookup = checkIndex();
        if (lookup != 1) return lookup;
        var ids = ExtraCodecs.idResolverCodec(IdCalls::to, IdCalls::from, -1);
        var either = ExtraCodecs.orCompressed(Codec.STRING, ids);
        if (writes != 0) return -1;
        var ops = JavaOps.INSTANCE;
        if (((Number) ids.encodeStart(ops, "blue").getOrThrow()).intValue() != 37) return -2;
        if (!"blue".equals(ids.parse(ops, 37).getOrThrow())) return -3;
        if (!ids.parse(ops, 88).error().orElseThrow().message().equals("Unknown element id: 88")) return -4;
        if (!ids.encodeStart(ops,"bad").error().orElseThrow().message().equals("Element with unknown id: bad")) return -5;
        if (!"blue".equals(either.encodeStart(ops, "blue").getOrThrow())) return -6;
        if (writes != 4) return -7;
        if (either.encodeStart(JsonOps.COMPRESSED, "blue").getOrThrow().getAsInt() != 37) return -8;
        try { ids.encodeStart(ops, "throw"); return -9; }
        catch (IllegalArgumentException expected) { return writes; }
    }
    public static void main(String[] args) { System.out.println(test()); }
}
