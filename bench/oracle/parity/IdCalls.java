import com.mojang.serialization.*;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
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
    static int checkRanges() {
        var stream = java.util.stream.IntStream.range(-2, 4);
        var right = stream.spliterator();
        var left = right.trySplit();
        if (left == null || left.estimateSize() != 3 || right.estimateSize() != 3) return -15;
        int[] result = {0};
        java.util.function.IntConsumer take = value -> result[0] = result[0] * 10 + value + 3;
        left.forEachRemaining(take);
        right.forEachRemaining(take);
        if (result[0] != 123456 || right.tryAdvance(take)) return -16;
        try { stream.spliterator(); return -17; } catch (IllegalStateException expected) {}
        if (java.util.stream.IntStream.range(5, 2).spliterator().estimateSize() != 0) return -18;
        if (java.util.stream.IntStream.rangeClosed(Integer.MIN_VALUE, Integer.MAX_VALUE)
            .spliterator().estimateSize() != 4294967296L) return -19;
        var list = com.google.common.collect.ImmutableList.of("blue", "red", "orange");
        var split = list.spliterator();
        int[] digits = {0};
        split.forEachRemaining(s -> digits[0] = digits[0] * 10 + s.length());
        if (digits[0] != 436) return -20;
        return 1;
    }
    static int checkStyles() {
        if (Boolean.valueOf(true) != Boolean.TRUE || Boolean.valueOf(false) != Boolean.FALSE ||
            Boolean.valueOf(false) == Boolean.valueOf(true)) return -29;
        var message = Component.translatable("probe.message");
        var other = Component.literal("other");
        var base = Style.EMPTY.withBold(true).withColor(0x123456);
        if (message.getStyle() != Style.EMPTY || message.withStyle(base) != message ||
            message.getStyle() != base || other.getStyle() != Style.EMPTY) return -21;
        var overlay = Style.EMPTY.withBold(false).withItalic(true);
        var result = message.withStyle(overlay).getStyle();
        if (result.isBold()) return -22;
        if (!result.isItalic()) return -27;
        if (result.getColor().getValue() != 0x123456) return -28;
        if (!base.isBold() || base.isItalic() || overlay.getColor() != null) return -23;
        if (message.withStyle(Style.EMPTY).getStyle() != result) return -24;
        try { message.withStyle((Style) null); return -25; }
        catch (NullPointerException expected) { return message.getStyle() == result ? 1 : -26; }
    }
    public static int test() {
        int styles = checkStyles();
        if (styles != 1) return styles;
        int ranges = checkRanges();
        if (ranges != 1) return ranges;
        java.util.Map.Entry<String,String> entry = new java.util.AbstractMap.SimpleEntry<>("red", "old");
        if (!"old".equals(entry.setValue("new")) || !"new".equals(entry.getValue())) return -13;
        var names = com.google.common.collect.ImmutableMap.<String,String>builder()
            .put(entry).put("blue", "second").build();
        if (!"new".equals(names.get("red")) || !"second".equals(names.get("blue"))) return -14;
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
