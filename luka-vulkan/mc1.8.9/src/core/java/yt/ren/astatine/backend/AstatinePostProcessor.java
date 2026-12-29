package yt.ren.astatine.backend;

import java.util.Properties;
import yt.ren.astatine.config.AstatineOptions;

/** Bootstrap defaults for the optional Aether passes. The game owns the active framebuffers. */
public final class AstatinePostProcessor {
    private AstatinePostProcessor() {}

    public static Properties defaults() {
        Properties values = new Properties();
        values.setProperty("graphics.motion_blur.enabled", Boolean.toString(AstatineOptions.MOTION_BLUR.getBoolean()));
        values.setProperty("graphics.motion_blur.strength", Integer.toString(AstatineOptions.MOTION_BLUR_STRENGTH.getInt()));
        values.setProperty("ui_blur.radius", Integer.toString(AstatineOptions.blurRadius()));
        values.setProperty("ui_blur.half_resolution", Boolean.toString(AstatineOptions.PERFORMANCE_MODE.getBoolean()));
        return values;
    }
}
