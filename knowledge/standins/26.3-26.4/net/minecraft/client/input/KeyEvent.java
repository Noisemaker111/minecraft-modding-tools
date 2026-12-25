package mmt.standin.net.minecraft.client.input;

/**
 * 26.3's KeyEvent(key, scancode, modifiers) on 26.4, which also says whether the press is a repeat.
 *
 * Read from both releases: 26.3 had no such flag, and code that makes its own KeyEvent means one press. 26.4's keyboard
 * handler sets it only for the operating system's key repeats.
 */
public final class KeyEvent {

    private KeyEvent() {}

    public static boolean last(int key, int scancode, int modifiers) {
        return false;
    }
}
