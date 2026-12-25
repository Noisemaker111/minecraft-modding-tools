package mmt.standin.net.minecraft.client;

/**
 * 26.3's MouseHandler.xpos() and ypos() on 26.4.
 *
 * Read from both releases: 26.3's methods returned the fields xpos and ypos, the cursor's place in window pixels. 26.4
 * keeps both fields, private, and dropped the methods, so the answer reads the field.
 */
public final class MouseHandler {

    private MouseHandler() {}

    public static double xpos(net.minecraft.client.MouseHandler self) {
        return self.xpos;
    }

    public static double ypos(net.minecraft.client.MouseHandler self) {
        return self.ypos;
    }
}
