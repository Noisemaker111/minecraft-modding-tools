package mmt.standin.net.minecraft.client.gui.screens;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;

import static mmt.standin.net.minecraft.client.gui.GuiGraphics.at;

/**
 * 1.19.4's Screen rendering, tooltips and itemRenderer field on 1.20.
 *
 * Read from both releases: 1.19.4's Screen drew tooltips at once with the pose stack it was given:
 * renderTooltip(pose, stack, x, y) the stack's tooltip lines and image, renderTooltip(pose, lines, image, x, y),
 * renderTooltip(pose, component, x, y), renderComponentTooltip(pose, components, x, y) and renderTooltip(pose,
 * charSequences, x, y), each in the screen's font (the client's font, set in init); its itemRenderer field was the
 * client's ItemRenderer. 1.20 moved the tooltips onto GuiGraphics, renderTooltip(font, ...) and
 * renderComponentTooltip(font, ...), the same drawing, and dropped the field. Each old call is the new one in the
 * client's font on a GuiGraphics made with 1.20's public constructor over the game's buffer source, its pose set to the
 * old stack's top, flushed after; the field reads Minecraft.getItemRenderer().
 * The render and background methods in the two game jars show the same move to GuiGraphics. The inherited
 * PoseStack overloads preserve explicit super calls and the static adapters dispatch ordinary calls to the receiver.
 *
 * Agrees with Fabric's 1.20 post (https://fabricmc.net/2023/05/25/120.html): "`drawTooltip` (replaces
 * `Screen#renderTooltip`)".
 */
public abstract class Screen extends net.minecraft.client.gui.screens.Screen {

    protected Screen(Component title) {
        super(title);
    }

    public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = at(pose);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
    }

    public void renderBackground(PoseStack pose) {
        GuiGraphics graphics = at(pose);
        super.renderBackground(graphics);
        graphics.flush();
    }

    public void renderDirtBackground(PoseStack pose) {
        GuiGraphics graphics = at(pose);
        super.renderDirtBackground(graphics);
        graphics.flush();
    }

    public final void renderWithTooltip(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = at(pose);
        super.renderWithTooltip(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
    }

    protected void renderComponentHoverEffect(PoseStack pose, Style style, int x, int y) {
        renderComponentHoverEffect(this, pose, style, x, y);
    }

    protected List getTooltipFromItem(ItemStack stack) {
        return getTooltipFromItem(this, stack);
    }

    protected void renderTooltip(PoseStack pose, ItemStack stack, int x, int y) {
        renderTooltip(this, pose, stack, x, y);
    }

    public void renderTooltip(PoseStack pose, List lines, Optional image, int x, int y) {
        renderTooltip(this, pose, lines, image, x, y);
    }

    public void renderTooltip(PoseStack pose, Component line, int x, int y) {
        renderTooltip(this, pose, line, x, y);
    }

    public void renderComponentTooltip(PoseStack pose, List lines, int x, int y) {
        renderComponentTooltip(this, pose, lines, x, y);
    }

    public void renderTooltip(PoseStack pose, List lines, int x, int y) {
        renderTooltip(this, pose, lines, x, y);
    }

    public static void render(net.minecraft.client.gui.screens.Screen self, PoseStack pose, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = at(pose);
        self.render(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
    }

    public static void renderBackground(net.minecraft.client.gui.screens.Screen self, PoseStack pose) {
        GuiGraphics graphics = at(pose);
        self.renderBackground(graphics);
        graphics.flush();
    }

    public static void renderDirtBackground(net.minecraft.client.gui.screens.Screen self, PoseStack pose) {
        GuiGraphics graphics = at(pose);
        self.renderDirtBackground(graphics);
        graphics.flush();
    }

    public static void renderComponentHoverEffect(net.minecraft.client.gui.screens.Screen self, PoseStack pose, Style style, int x, int y) {
        GuiGraphics graphics = at(pose);
        graphics.renderComponentHoverEffect(Minecraft.getInstance().font, style, x, y);
        graphics.flush();
    }

    public static List getTooltipFromItem(net.minecraft.client.gui.screens.Screen self, ItemStack stack) {
        return net.minecraft.client.gui.screens.Screen.getTooltipFromItem(Minecraft.getInstance(), stack);
    }

    public static void renderTooltip(net.minecraft.client.gui.screens.Screen self, PoseStack pose, ItemStack stack, int x, int y) {
        GuiGraphics graphics = at(pose);
        graphics.renderTooltip(Minecraft.getInstance().font, stack, x, y);
        graphics.flush();
    }

    public static void renderTooltip(net.minecraft.client.gui.screens.Screen self, PoseStack pose, List lines, Optional image, int x, int y) {
        GuiGraphics graphics = at(pose);
        graphics.renderTooltip(Minecraft.getInstance().font, lines, image, x, y);
        graphics.flush();
    }

    public static void renderTooltip(net.minecraft.client.gui.screens.Screen self, PoseStack pose, Component line, int x, int y) {
        GuiGraphics graphics = at(pose);
        graphics.renderTooltip(Minecraft.getInstance().font, line, x, y);
        graphics.flush();
    }

    public static void renderComponentTooltip(net.minecraft.client.gui.screens.Screen self, PoseStack pose, List lines, int x, int y) {
        GuiGraphics graphics = at(pose);
        graphics.renderComponentTooltip(Minecraft.getInstance().font, lines, x, y);
        graphics.flush();
    }

    public static void renderTooltip(net.minecraft.client.gui.screens.Screen self, PoseStack pose, List lines, int x, int y) {
        GuiGraphics graphics = at(pose);
        graphics.renderTooltip(Minecraft.getInstance().font, lines, x, y);
        graphics.flush();
    }

    public static ItemRenderer itemRenderer(net.minecraft.client.gui.screens.Screen self) {
        return Minecraft.getInstance().getItemRenderer();
    }
}
