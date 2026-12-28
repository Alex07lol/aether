package dev.aether.fabric.input;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.movement.RawInputModule;
import net.minecraft.util.MouseHelper;

/**
 * Replaces the game's mouse helper while Raw Input is on: the camera turns by the deltas that
 * {@link RawMouseInput} collected from the device, scaled by the module's sensitivity setting.
 * Y is flipped because the device reports down as positive and the game expects up as positive.
 */
public final class RawMouseHelper extends MouseHelper {

    private final MouseScale x = new MouseScale();
    private final MouseScale y = new MouseScale();

    @Override
    public void mouseXYChange() {
        if (!RawMouseInput.readerReady()) {
            x.clear();
            y.clear();
            super.mouseXYChange();
            return;
        }
        // Drain LWJGL deltas too, so switching back never replays accumulated motion.
        super.mouseXYChange();
        int sensitivity = 100;
        AbstractModule module = AbstractModule.getModule(RawInputModule.ID);
        if (module != null) {
            sensitivity = module.intValue("sensitivity", 100);
        }
        this.deltaX = x.apply(RawMouseInput.takeX(), sensitivity);
        this.deltaY = -y.apply(RawMouseInput.takeY(), sensitivity);
    }
}
