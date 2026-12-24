package dev.aether.menu.comp;

import dev.aether.gui.AetherFont;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiTheme;

/**
 * Search input field with instant filtering, case-insensitive matching,
 * placeholder text, clear button, blinking caret, and keyboard focus handling.
 */
public final class UiSearchBox {

    public static final float DEFAULT_WIDTH = 175.0F;
    public static final float HEIGHT = 22.0F;

    private final Runnable onChange;
    private final StringBuilder text = new StringBuilder();
    private final String placeholder;
    private float width = DEFAULT_WIDTH;
    private boolean focused;
    private float focusAnim;

    public UiSearchBox(Runnable onChange) {
        this(onChange, "Search modules...");
    }

    public UiSearchBox(Runnable onChange, String placeholder) {
        this.onChange = onChange;
        this.placeholder = placeholder == null ? "Search..." : placeholder;
    }

    public void setWidth(float width) {
        this.width = Math.max(90.0F, width);
    }

    public float width() {
        return width;
    }

    public String text() {
        return text.toString();
    }

    public void setText(String value) {
        text.setLength(0);
        if (value != null) {
            text.append(value);
        }
        changed();
    }

    public boolean focused() {
        return focused;
    }

    public void setFocused(boolean focused) {
        this.focused = focused;
    }

    public void update() {
        float target = focused ? 1.0F : 0.0F;
        focusAnim += (target - focusAnim) * Math.min(1.0F, 0.30F);
    }

    public void draw(float x, float y, double mx, double my) {
        boolean hot = mx >= x && mx < x + width && my >= y && my < y + HEIGHT;
        int bg = focused || hot ? UiTheme.cardHover() : UiTheme.card();
        int borderColor = focused ? UiTheme.withAlpha(UiTheme.accent(), 200) : UiTheme.border();

        UiCanvas.roundRect(x, y, width, HEIGHT, 6.0F, bg);
        UiCanvas.outline(x, y, width, HEIGHT, 6.0F, borderColor, 1.0F);

        float textY = y + (HEIGHT - AetherFont.height(9.0F)) / 2.0F;
        AetherFont.drawIcon(UiIcon.SEARCH, 9.5F, x + 7.0F, textY,
            focused ? UiTheme.accent() : UiTheme.textFaint());

        boolean hasText = text.length() > 0;
        float textX = x + 21.0F;
        float maxTextW = width - (hasText ? 38.0F : 26.0F);

        if (!hasText) {
            AetherFont.draw(9.0F, placeholder, textX, textY, UiTheme.textFaint());
        } else {
            String shown = AetherFont.trim(9.0F, text.toString(), (int) maxTextW);
            AetherFont.draw(9.0F, shown, textX, textY, UiTheme.text());
        }

        if (focused && (System.currentTimeMillis() / 550L) % 2L == 0L) {
            String shown = hasText ? AetherFont.trim(9.0F, text.toString(), (int) maxTextW) : "";
            float caretX = textX + AetherFont.width(9.0F, shown);
            UiCanvas.roundRect(caretX, textY + 1.0F, 1.0F, Math.max(7.0F, AetherFont.height(9.0F) - 2.0F),
                0.0F, UiTheme.accent());
        }

        if (hasText) {
            Rect clear = clearRect(x, y);
            boolean clearHot = clear.contains(mx, my);
            AetherFont.drawIcon(UiIcon.DISMISS, 8.5F, clear.x + 3.0F, textY + 0.5F,
                clearHot ? UiTheme.text() : UiTheme.textFaint());
        }
    }

    private Rect clearRect(float x, float y) {
        return new Rect(x + width - 18.0F, y + 2.0F, 16.0F, HEIGHT - 4.0F);
    }

    public boolean click(float x, float y, double mx, double my, int button) {
        if (button != 0) {
            return false;
        }
        if (text.length() > 0 && clearRect(x, y).contains(mx, my)) {
            setText("");
            focused = true;
            return true;
        }
        if (mx >= x && mx < x + width && my >= y && my < y + HEIGHT) {
            focused = true;
            return true;
        }
        return false;
    }

    /** Defocuses when a click lands elsewhere. */
    public boolean clickOutside(double mx, double my) {
        if (focused) {
            focused = false;
            return true;
        }
        return false;
    }

    /** @return true when the key was consumed (the field is focused). */
    public boolean key(char typedChar, int keyCode) {
        if (!focused) {
            return false;
        }
        if (keyCode == 1) { // ESC
            if (text.length() > 0) {
                setText("");
            } else {
                focused = false;
            }
            return true;
        }
        if (keyCode == 14) { // BACKSPACE
            if (text.length() > 0) {
                text.deleteCharAt(text.length() - 1);
                changed();
            }
            return true;
        }
        if (keyCode == 28 || keyCode == 156) { // ENTER
            focused = false;
            return true;
        }
        // Ctrl+A / Ctrl+Backspace quick clear
        if (keyCode == 47 && org.lwjgl.input.Keyboard.isKeyDown(org.lwjgl.input.Keyboard.KEY_LCONTROL)) {
            String clip = net.minecraft.client.gui.GuiScreen.getClipboardString();
            if (clip != null && !clip.isEmpty()) {
                for (int i = 0; i < clip.length(); i++) {
                    char c = clip.charAt(i);
                    if (c >= 32 && c < 127) {
                        text.append(c);
                    }
                }
                changed();
            }
            return true;
        }
        if (typedChar >= 32 && typedChar < 127) {
            text.append(typedChar);
            changed();
            return true;
        }
        return true;
    }

    private void changed() {
        if (onChange != null) {
            onChange.run();
        }
    }
}
