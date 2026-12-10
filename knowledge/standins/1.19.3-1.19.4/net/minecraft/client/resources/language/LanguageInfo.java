package mmt.standin.net.minecraft.client.resources.language;

import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * 1.19.3 kept the language code on LanguageInfo as well as in LanguageManager's map. In 1.19.4 the same resource
 * metadata still populates the map, but the code survives only as its key. Match the metadata object by identity
 * because distinct codes can have identical names, regions and direction flags.
 */
public final class LanguageInfo {

    private LanguageInfo() {}

    public static String getCode(net.minecraft.client.resources.language.LanguageInfo self) {
        net.minecraft.client.resources.language.LanguageManager manager = Minecraft.getInstance().getLanguageManager();
        for (Object raw : manager.getLanguages().entrySet()) {
            Map.Entry entry = (Map.Entry) raw;
            if (entry.getValue() == self) {
                return (String) entry.getKey();
            }
        }
        if (self == net.minecraft.client.resources.language.LanguageManager.DEFAULT_LANGUAGE) {
            return net.minecraft.client.resources.language.LanguageManager.DEFAULT_LANGUAGE_CODE;
        }
        throw new IllegalArgumentException("Language metadata has no code in the game's language manager");
    }
}
