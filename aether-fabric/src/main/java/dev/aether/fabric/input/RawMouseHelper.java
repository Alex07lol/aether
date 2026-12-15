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

    @Override
    public void mouseXYChange() {
        int sensitivity = 100;
        AbstractModule module = AbstractModule.getModule(RawInputModule.ID);
        if (module != null) {
            sensitivity = module.intValue("sensitivity", 100);
        }
        this.deltaX = RawMouseInput.takeX() * sensitivity / 100;
        this.deltaY = -RawMouseInput.takeY() * sensitivity / 100;
    }
}
