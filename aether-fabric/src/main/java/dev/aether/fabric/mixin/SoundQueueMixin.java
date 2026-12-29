package dev.aether.fabric.mixin;

import java.util.Collections;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import paulscode.sound.CommandObject;
import paulscode.sound.SoundSystem;

@Mixin(value = SoundSystem.class, remap = false)
public abstract class SoundQueueMixin {
    @Shadow protected List<CommandObject> commandQueue;
    @Unique private volatile List<CommandObject> aether$queue;

    // Install before the command thread starts. Only the consumer removes commands.
    // The original THREAD_SYNC lock still serializes all device and source operations.
    @Inject(method = "init", at = @At(value = "FIELD",
        target = "Lpaulscode/sound/SoundSystem;commandQueue:Ljava/util/List;",
        opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER), require = 1)
    private void aether$initQueue(CallbackInfo ci) {
        commandQueue = Collections.synchronizedList(commandQueue);
        aether$queue = commandQueue;
    }

    @Inject(method = "cleanup", at = @At("HEAD"), require = 1)
    private void aether$stopQueue(CallbackInfo ci) {
        aether$queue = null;
    }

    @Inject(method = "CommandQueue", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$enqueue(CommandObject command, CallbackInfoReturnable<Boolean> cir) {
        // Null drains the FIFO on the audio thread. Only bypass the device lock for enqueue.
        List<CommandObject> queue = aether$queue;
        if (command != null && queue != null) cir.setReturnValue(queue.add(command));
    }
}
