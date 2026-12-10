package mmt.standin.net.minecraft;

import static net.minecraft.ChatFormatting.RESET;
import static net.minecraft.ChatFormatting.getByCode;

/** 1.15.2 getLastColors keeps legacy codes since the last color or reset. 1.16 retains getByCode and isFormat. */
public final class ChatFormatting {

    private ChatFormatting() {}

    public static String getLastColors(String text) {
        StringBuilder codes = new StringBuilder();
        for (int i = text.indexOf('\u00a7'); i >= 0 && i + 1 < text.length(); i = text.indexOf('\u00a7', i + 1)) {
            net.minecraft.ChatFormatting format = getByCode(text.charAt(i + 1));
            if (format != null) {
                if (!format.isFormat()) {
                    codes.setLength(0);
                }
                if (format != RESET) {
                    codes.append(format);
                }
            }
        }
        return codes.toString();
    }
}
