package dev.aether.fabric.ui;

/** True only when the entire world framebuffer will be hidden by opaque UI. */
public interface WorldCover {
    boolean coversWorld();
}
