package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.TimeChangerModule;

/**
 * Visual-only time changer math. World time, moon phase and the event clock are never touched;
 * only the celestial angle read uses this shifted value.
 */
public final class TimeChangerState {

    private TimeChangerState() {
    }

    public static long visualTime(long realWorldTime) {
        AbstractModule module = AbstractModule.getModule(TimeChangerModule.ID);
        if (module == null || !module.isEnabled()) {
            return realWorldTime;
        }
        int offset = module.intValue("time", 0);
        int speedPercent = Math.max(0, module.intValue("speed", 100));
        if (speedPercent == 100) {
            return realWorldTime + (long) offset;
        }
        double scaled = (double) realWorldTime * (speedPercent / 100.0D);
        return (long) Math.floor(scaled) + (long) offset;
    }
}
