package dev.aether.menu.comp;

import dev.aether.ui.Rect;

/**
 * The icon buttons a detail header carries, laid out right to left from the header's right edge.
 * <p>
 * Screens address a button by its index and draw from the same box the click path tests, so a header
 * cannot gain a second copy of the geometry.
 */
public final class HeaderActions {

    private static final float SIZE = 18.0F;
    private static final float PITCH = 24.0F;
    private static final float RIGHT_INSET = 12.0F;

    private HeaderActions() {
    }

    /**
     * @param px    left edge of the header
     * @param py    top edge of the header
     * @param pw    width of the header
     * @param index 0 for the right-most button, rising to the left
     */
    public static Rect slot(float px, float py, float pw, int index) {
        return new Rect(px + pw - RIGHT_INSET - SIZE - index * PITCH, py + 7.0F, SIZE, SIZE);
    }
}
