package dev.aether.fabric.service;

import dev.aether.module.impl.interface_.NotificationsModule;

public final class NotificationSettingsTest {
    public static void main(String[] args) {
        NotificationsModule mod = new NotificationsModule();
        mod.enable();
        mod.setNumberValue("durationSeconds", 7);
        NotificationService.push(NotificationService.Level.INFO, "title", "msg", 2000);
        NotificationService.Entry e = NotificationService.active().get(0);
        if (e.expiresMs - e.createdMs != 7000) throw new AssertionError("duration");
        mod.setBoolValue("doNotDisturb", true);
        if (!NotificationService.isDoNotDisturb()) throw new AssertionError("DND");
        mod.disable();
        if (NotificationService.isDoNotDisturb() || !NotificationService.active().isEmpty())
            throw new AssertionError("disabled");
        System.out.println("NotificationSettingsTest passed");
    }
}
