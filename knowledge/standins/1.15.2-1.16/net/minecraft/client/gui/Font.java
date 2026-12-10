package mmt.standin.net.minecraft.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.List;
import mmt.standin.net.minecraft.ChatFormatting;
import net.minecraft.client.StringSplitter;

/**
 * 1.15.2's Font.draw, drawShadow and legacy string wrapping on 1.16.
 *
 * Read from both releases: 1.15.2 drew a string at (x, y) with the current OpenGL model-view matrix; 1.16 takes a
 * PoseStack whose top pose is multiplied in as well, and still draws with OpenGL's model-view matrix. A new PoseStack's
 * pose is the identity, so drawing with one draws where 1.15.2 did.
 * 1.15.2 split returns strings with legacy formatting carried onto each line. 1.16 split returns FormattedText.
 * Keep the old line breaking and String results, with glyph advances supplied by the 1.16 StringSplitter.
 *
 * Fabric's 1.16 post (https://fabricmc.net/2020/06/23/116.html) does not mention it; this is from the game's code alone.
 */
public final class Font {

    private Font() {}

    public static int draw(net.minecraft.client.gui.Font self, String text, float x, float y, int color) {
        return self.draw(new PoseStack(), text, x, y, color);
    }

    public static int drawShadow(net.minecraft.client.gui.Font self, String text, float x, float y, int color) {
        return self.drawShadow(new PoseStack(), text, x, y, color);
    }

    public static List<String> split(net.minecraft.client.gui.Font self, String text, int width) {
        return Arrays.asList(insertLineBreaks(self, text, width).split("\n"));
    }

    public static String insertLineBreaks(net.minecraft.client.gui.Font self, String text, int width) {
        StringBuilder wrapped = new StringBuilder();
        while (!text.isEmpty()) {
            int end = indexAtWidth(self, text, width);
            if (end == text.length()) {
                return wrapped.append(text).toString();
            }
            String line = text.substring(0, end);
            char separator = text.charAt(end);
            int next = separator == ' ' || separator == '\n' ? end + 1 : end;
            wrapped.append(line).append('\n');
            text = ChatFormatting.getLastColors(line) + text.substring(next);
        }
        return wrapped.toString();
    }

    public static int indexAtWidth(net.minecraft.client.gui.Font self, String text, int width) {
        StringSplitter splitter = self.getSplitter();
        int limit = Math.max(1, width);
        int lastSpace = -1;
        float advance = 0;
        boolean bold = false;
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (character == '\n') {
                return i;
            }
            if (character == '\u00a7') {
                if (i + 1 < text.length()) {
                    net.minecraft.ChatFormatting format = net.minecraft.ChatFormatting.getByCode(text.charAt(++i));
                    if (format != null) {
                        bold = format == net.minecraft.ChatFormatting.BOLD || (format.isFormat() && bold);
                    }
                }
                continue;
            }
            if (character == ' ') {
                lastSpace = i;
            }
            float previous = advance;
            advance += splitter.stringWidth(String.valueOf(character)) + (bold ? 1 : 0);
            if (advance > limit) {
                int end = previous == 0 ? i + 1 : i;
                return end < text.length() && lastSpace >= 0 && lastSpace < end ? lastSpace : end;
            }
        }
        return text.length();
    }
}
