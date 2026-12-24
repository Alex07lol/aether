package dev.aether.hud;

/**
 * A HUD element's on-screen extent, in GUI pixels at the element's own scale.
 * <p>
 * Anchors and groups need a size to line one element up against another, but the layout model
 * deliberately does not store one: the size belongs to whatever draws the element (the Forge HUD
 * renderer measures it each frame). This value carries that measurement across the boundary, and a
 * zero size means "not measured yet" so an anchor falls back to a plain offset instead of guessing.
 */
public final class HudSize {

    public static final HudSize UNKNOWN = new HudSize(0, 0);

    private final int width;
    private final int height;

    public HudSize(int width, int height) {
        this.width = Math.max(0, width);
        this.height = Math.max(0, height);
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public boolean isKnown() {
        return width > 0 && height > 0;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof HudSize)) {
            return false;
        }
        HudSize that = (HudSize) other;
        return width == that.width && height == that.height;
    }

    @Override
    public int hashCode() {
        return width * 31 + height;
    }

    @Override
    public String toString() {
        return width + "x" + height;
    }

    /** Supplies the measured size of an element; the Forge renderer implements this per frame. */
    public interface Source {
        HudSize sizeOf(String id);
    }
}
