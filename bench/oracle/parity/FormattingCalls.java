import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

public final class FormattingCalls {
    public static int check() {
        MutableComponent text = Component.literal("one");
        MutableComponent other = Component.literal("two");
        if (text.withStyle(ChatFormatting.BOLD) != text) return -1;
        Style first = text.getStyle();
        if (!first.isBold() || first.getColor() != null) return -2;
        if (text.withStyle(ChatFormatting.RED) != text) return -3;
        Style red = text.getStyle();
        if (red.getColor().getValue() != 0xff5555 || !red.isBold()) return -4;
        if (first.getColor() != null || other.getStyle() != Style.EMPTY) return -5;
        text.withStyle(ChatFormatting.UNDERLINE).withStyle(ChatFormatting.ITALIC);
        if (!text.getStyle().isUnderlined() || !text.getStyle().isItalic()) return -6;
        Style before = text.getStyle();
        try {
            text.withStyle((ChatFormatting)null);
            return -7;
        } catch (NullPointerException expected) {
            if (text.getStyle() != before) return -8;
        }
        if (text.withStyle(ChatFormatting.RESET) != text || text.getStyle() != Style.EMPTY) return -9;
        other.withStyle(ChatFormatting.BLUE).withStyle(ChatFormatting.GOLD);
        if (other.getStyle().isBold() || text.getStyle() != Style.EMPTY) return -10;
        if (text.setStyle(red) != text || text.getStyle() != red) return -11;
        if (text.setStyle(null) != text || text.getStyle() != null) return -12;
        try {
            text.withStyle(ChatFormatting.BOLD);
            return -13;
        } catch (NullPointerException expected) {
            if (text.getStyle() != null) return -14;
        }
        return other.getStyle().getColor().getValue();
    }

    public static void main(String[] args) {
        System.out.println(check());
    }
}
