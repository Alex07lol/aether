package dev.aether.module.impl.interface_;

import dev.aether.fabric.service.NotificationService;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Centralized notification toast manager settings. */
public final class NotificationsModule extends AbstractModule {

    public static final String ID = "interface_notifications";

    public NotificationsModule() {
        super(ModuleMetadata.builder(ID, "Notifications")
            .category(ModuleCategory.INTERFACE)
            .description("Control HUD notification toasts, duration, and Do-Not-Disturb mode")
            .build());
        addBool("doNotDisturb", "Do Not Disturb", false)
            .onChange(this::sync);
        addNumber("durationSeconds", "Duration (s)", 4, 1, 10, 1).onChange(this::sync);
    }

    @Override
    protected void onEnable() {
        sync();
    }

    private void sync() {
        if (!isEnabled()) return;
        NotificationService.setDurationSeconds(intValue("durationSeconds", 4));
        NotificationService.setDoNotDisturb(boolValue("doNotDisturb", false));
    }

    @Override
    protected void onDisable() {
        NotificationService.setDurationSeconds(0);
        NotificationService.setDoNotDisturb(false);
        NotificationService.clear();
    }
}
