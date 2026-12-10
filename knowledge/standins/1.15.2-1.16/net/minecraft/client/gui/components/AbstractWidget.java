package mmt.standin.net.minecraft.client.gui.components;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.TextComponent;

/**
 * 1.15.2's widgets store a String label, narrate it with I18n and draw in the current OpenGL model-view matrix.
 * 1.16 stores a Component and multiplies a PoseStack pose by that same matrix. Pass an identity pose for old calls.
 */
public abstract class AbstractWidget extends net.minecraft.client.gui.components.AbstractWidget {

    public AbstractWidget(int x, int y, String message) {
        this(x, y, 200, 20, message);
    }

    public AbstractWidget(int x, int y, int width, int height, String message) {
        super(x, y, width, height, new TextComponent(message));
    }

    public void setMessage(String message) {
        super.setMessage(new TextComponent(message));
    }

    public void render(int mouseX, int mouseY, float partialTick) {
        super.render(new PoseStack(), mouseX, mouseY, partialTick);
    }

    public static String getMessage(net.minecraft.client.gui.components.AbstractWidget self) {
        return self.getMessage().getString();
    }

    public static void setMessage(net.minecraft.client.gui.components.AbstractWidget self, String message) {
        self.setMessage(new TextComponent(message));
    }

    public static String getNarrationMessage(net.minecraft.client.gui.components.AbstractWidget self) {
        String message = getMessage(self);
        return message.isEmpty() ? "" : I18n.get("gui.narrate.button", message);
    }

    public static void render(net.minecraft.client.gui.components.AbstractWidget self, int mouseX, int mouseY,
            float partialTick) {
        self.render(new PoseStack(), mouseX, mouseY, partialTick);
    }
}
