package mmt.standin.net.minecraft.client.gui.screens;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 1.21.5's ConfirmScreen extension points on 1.21.6.
 *
 * The old screen constructed its buttons through addButtons(int y) and tracked all addExitButton calls for setDelay.
 * The new screen builds a LinearLayout instead and delays only its own two buttons. Keep the old layout and hooks
 * for subclasses that expect to position and delay their own buttons. The parent still owns narration and keyboard
 * handling. See the ConfirmScreen section of NeoForge's 1.21.6 primer
 * (https://github.com/neoforged/.github/blob/main/primers/1.21.6/index.md, CC BY 4.0).
 */
public class ConfirmScreen extends net.minecraft.client.gui.screens.ConfirmScreen {

    private static final int LINE_HEIGHT = 9;
    private static final int MESSAGE_GAP = 20;
    private static final int BUTTON_WIDTH = 150;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 10;

    private final Component message;
    private final Component yesButton;
    private final Component noButton;
    private final BooleanConsumer response;
    private final List<Button> exitButtons = new ArrayList<>();
    private MultiLineLabel messageLabel = MultiLineLabel.EMPTY;
    private int delay;

    public ConfirmScreen(BooleanConsumer response, Component title, Component message) {
        this(response, title, message, CommonComponents.GUI_YES, CommonComponents.GUI_NO);
    }

    public ConfirmScreen(BooleanConsumer response, Component title, Component message, Component yesButton, Component noButton) {
        super(response, title, message, yesButton, noButton);
        this.response = response;
        this.message = message;
        this.yesButton = yesButton;
        this.noButton = noButton;
    }

    @Override
    public void init() {
        messageLabel = MultiLineLabel.create(font, message, width - 50);
        int buttonsY = Mth.clamp(messageY() + messageHeight() + MESSAGE_GAP, height / 6 + 96, height - 24);
        exitButtons.clear();
        addButtons(buttonsY);
    }

    @Override
    public void repositionElements() {
        rebuildWidgets();
    }

    protected void addButtons(int y) {
        int x = width / 2 - BUTTON_WIDTH - BUTTON_GAP / 2;
        addExitButton(Button.builder(yesButton, button -> response.accept(true)).bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        addExitButton(Button.builder(noButton, button -> response.accept(false)).bounds(x + BUTTON_WIDTH + BUTTON_GAP, y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
    }

    protected void addExitButton(Button button) {
        addRenderableWidget(button);
        exitButtons.add(button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(font, title, width / 2, titleY(), 0xFFFFFFFF);
        messageLabel.renderCentered(graphics, width / 2, messageY());
    }

    private int titleY() {
        return Mth.clamp((height - messageHeight()) / 2 - MESSAGE_GAP - LINE_HEIGHT, 10, 80);
    }

    private int messageY() {
        return titleY() + MESSAGE_GAP;
    }

    private int messageHeight() {
        return messageLabel.getLineCount() * LINE_HEIGHT;
    }

    @Override
    public void setDelay(int ticks) {
        delay = ticks;
        for (Button button : exitButtons) {
            button.active = false;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (--delay == 0) {
            for (Button button : exitButtons) {
                button.active = true;
            }
        }
    }
}
