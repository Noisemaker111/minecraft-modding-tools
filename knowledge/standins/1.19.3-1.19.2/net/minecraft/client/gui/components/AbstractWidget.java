package mmt.standin.net.minecraft.client.gui.components;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 1.19.3's AbstractWidget.setTooltip, setTooltipDelay and its tooltip field on 1.19.2.
 *
 * Read from both releases: 1.19.3 gave every widget a tooltip, drawn by the widget when hovered (after its delay) or
 * focused. 1.19.2's widgets have no tooltip; its buttons draw hover text through the OnTooltip they are made with.
 * Here a widget's tooltip is held beside it (a weak map, so a dropped widget is not kept), and a button that
 * Button$Builder made draws it through its OnTooltip, on the screen showing, as 1.19.2's buttons draw theirs.
 *
 * Not exact: a tooltip set on a widget Button$Builder did not make (a mod's own widget or a 1.19.2 button) is kept and
 * read back, but not drawn: 1.19.2 gives such a widget no place to draw one. A delay is not waited on.
 */
public final class AbstractWidget {

    private AbstractWidget() {}

    private static final Map<net.minecraft.client.gui.components.AbstractWidget, Tooltip> TOOLTIPS = new WeakHashMap<>();

    public static void setTooltip(net.minecraft.client.gui.components.AbstractWidget self, Tooltip tooltip) {
        if (tooltip == null) {
            TOOLTIPS.remove(self);
        } else {
            TOOLTIPS.put(self, tooltip);
        }
    }

    public static Tooltip tooltip(net.minecraft.client.gui.components.AbstractWidget self) {
        return TOOLTIPS.get(self);
    }

    public static void tooltip(net.minecraft.client.gui.components.AbstractWidget self, Tooltip tooltip) {
        setTooltip(self, tooltip);
    }

    public static void setTooltipDelay(net.minecraft.client.gui.components.AbstractWidget self, int delay) {
    }
}
