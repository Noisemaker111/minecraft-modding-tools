package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.resources.ResourceLocation;

/** The 1.15.2 ImageButton's String label becomes a Component in 1.16, with the same texture arguments. */
public class ImageButton extends net.minecraft.client.gui.components.ImageButton {

    public ImageButton(int x, int y, int width, int height, int u, int v, int hoverOffset, ResourceLocation texture,
            OnPress onPress) {
        super(x, y, width, height, u, v, hoverOffset, texture, onPress);
    }

    public ImageButton(int x, int y, int width, int height, int u, int v, int hoverOffset, ResourceLocation texture,
            int textureWidth, int textureHeight, OnPress onPress) {
        super(x, y, width, height, u, v, hoverOffset, texture, textureWidth, textureHeight, onPress);
    }

    public ImageButton(int x, int y, int width, int height, int u, int v, int hoverOffset, ResourceLocation texture,
            int textureWidth, int textureHeight, OnPress onPress, Component message) {
        super(x, y, width, height, u, v, hoverOffset, texture, textureWidth, textureHeight, onPress, message);
    }

    public ImageButton(int x, int y, int width, int height, int u, int v, int hoverOffset, ResourceLocation texture,
            int textureWidth, int textureHeight, OnPress onPress, String message) {
        super(x, y, width, height, u, v, hoverOffset, texture, textureWidth, textureHeight, onPress, new TextComponent(message));
    }

    public static net.minecraft.client.gui.components.ImageButton init(int x, int y, int width, int height, int u, int v,
            int hoverOffset, ResourceLocation texture, int textureWidth, int textureHeight, OnPress onPress, String message) {
        return new net.minecraft.client.gui.components.ImageButton(x, y, width, height, u, v, hoverOffset, texture,
            textureWidth, textureHeight, onPress, new TextComponent(message));
    }
}
