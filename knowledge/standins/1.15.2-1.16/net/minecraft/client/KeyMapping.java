package mmt.standin.net.minecraft.client;

/** 1.15.2's translated key label is a String. 1.16 returns the translated label as a Component. */
public final class KeyMapping {

    private KeyMapping() {}

    public static String getTranslatedKeyMessage(net.minecraft.client.KeyMapping self) {
        return self.getTranslatedKeyMessage().getString();
    }
}
