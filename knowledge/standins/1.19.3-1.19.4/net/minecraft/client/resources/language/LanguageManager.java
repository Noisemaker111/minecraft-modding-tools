package mmt.standin.net.minecraft.client.resources.language;

import net.minecraft.client.resources.language.LanguageInfo;

/**
 * 1.19.3 LanguageManager kept the selected LanguageInfo, falling back to the default when a requested code was
 * absent. 1.19.4 stores the code and resolves it from the language map when loading resources. Return the selected
 * entry from the same map, including the built-in default used before resources are loaded.
 */
public final class LanguageManager {

    private LanguageManager() {}

    public static LanguageInfo getSelected(net.minecraft.client.resources.language.LanguageManager self) {
        LanguageInfo selected = self.getLanguage(self.getSelected());
        if (selected != null) {
            return selected;
        }
        LanguageInfo fallback = self.getLanguage(net.minecraft.client.resources.language.LanguageManager.DEFAULT_LANGUAGE_CODE);
        return fallback != null ? fallback : net.minecraft.client.resources.language.LanguageManager.DEFAULT_LANGUAGE;
    }
}
