package mmt.standin.net.minecraft.locale;

/** 1.15.2 getElement looks up a translation and returns the key on a miss. 1.16 Language.getOrDefault does both. */
public final class Language {

    private Language() {}

    public static String getElement(net.minecraft.locale.Language self, String key) {
        return self.getOrDefault(key);
    }
}
