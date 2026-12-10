package mmt.standin.com.mojang.blaze3d.platform;

/**
 * 1.21.5's Window.setGuiScale(double) on 1.21.6.
 *
 * Both versions calculate the ordinary scale in whole numbers, but the old setter accepted fractions. The new
 * getter, setter and dimension calculations all use an int, so translate fractional scales to the nearest
 * positive scale and let the window update both scaled dimensions.
 */
public final class Window {

    private Window() {}

    public static void setGuiScale(com.mojang.blaze3d.platform.Window self, double scale) {
        self.setGuiScale(Math.clamp(Math.round(scale), 1, Integer.MAX_VALUE));
    }
}
