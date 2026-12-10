package mmt.standin.net.minecraft.client.gui.components;

/** 1.16.5's tick callback for custom widgets. 1.17 screens tick the widgets they own directly. */
public interface TickableWidget {
    void tick();
}
