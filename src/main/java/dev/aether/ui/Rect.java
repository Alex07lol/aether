package dev.aether.ui;

/**
 * A rectangle in menu units: the one geometry type the menu screens lay out with.
 * <p>
 * Drawing and hit-testing take the same {@link Rect}, so a screen cannot move a control without
 * moving the zone that answers for it.
 */
public final class Rect {

    public final float x;
    public final float y;
    public final float w;
    public final float h;

    public Rect(float x, float y, float w, float h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public boolean contains(double mx, double my) {
        return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
    }

    public float right() {
        return this.x + this.w;
    }

    public float bottom() {
        return this.y + this.h;
    }

    @Override
    public String toString() {
        return "Rect{" + this.x + ", " + this.y + ", " + this.w + "x" + this.h + "}";
    }
}
