package dev.aether.fabric.graphics;

import java.util.Properties;

/** Pack sky timing uses a 24-hour clock, with Minecraft tick zero at 06:00. */
public final class SkyLayer {
    public final String path, blend;
    public final float speed, x, y, z;
    private final int start, rise, fall, end, weather;

    public SkyLayer(Properties p, String root, int number) {
        String folder = root + "/sky/world0/";
        String file = p.getProperty("source", "sky" + number + ".png").trim();
        if (file.startsWith("~/")) file = root + "/" + file.substring(2);
        else if (file.startsWith("./")) file = folder + file.substring(2);
        else if (file.startsWith("/")) file = file.substring(1);
        else if (!file.contains("/")) file = folder + file;
        if (file.contains("..") || !file.matches("[a-zA-Z0-9_./-]+\\.png")) throw new IllegalArgumentException();
        path = file;
        blend = p.getProperty("blend", "add").trim();
        if (!blend.matches("add|alpha|replace|screen")) throw new IllegalArgumentException();
        if (p.containsKey("biomes") || p.containsKey("heights") || p.containsKey("days"))
            throw new IllegalArgumentException("Unsupported sky condition");
        speed = Boolean.parseBoolean(p.getProperty("rotate", "true").trim())
                ? Float.parseFloat(p.getProperty("speed", "1")) : 0;
        String[] a = p.getProperty("axis", "0 0 1").trim().split("\\s+");
        if (a.length != 3 || !Float.isFinite(speed) || speed < 0) throw new IllegalArgumentException();
        x = Float.parseFloat(a[2]);
        y = Float.parseFloat(a[1]);
        z = -Float.parseFloat(a[0]);
        float norm = x*x + y*y + z*z;
        if (!Float.isFinite(norm) || norm < 0.00001F) throw new IllegalArgumentException();
        int flags = 0;
        for (String w : p.getProperty("weather", "clear").trim().split("\\s+")) {
            if ("clear".equals(w)) flags |= 1;
            if ("rain".equals(w)) flags |= 2;
            if ("thunder".equals(w)) flags |= 4;
        }
        weather = flags;
        if (p.containsKey("startFadeIn")) {
            start = clock(p.getProperty("startFadeIn"));
            rise = Math.floorMod(clock(p.getProperty("endFadeIn")) - start, 24000);
            int finish = Math.floorMod(clock(p.getProperty("endFadeOut")) - start, 24000);
            end = finish == 0 ? 24000 : finish;
            fall = p.containsKey("startFadeOut")
                    ? Math.floorMod(clock(p.getProperty("startFadeOut")) - start, 24000) : end - rise;
            if (rise > fall || fall > end) throw new IllegalArgumentException();
        } else {
            start = rise = 0;
            fall = end = 24000;
        }
    }

    private static int clock(String text) {
        if (text == null || !text.trim().matches("([01]?[0-9]|2[0-3]):[0-5][0-9]")) throw new IllegalArgumentException();
        String[] hm = text.trim().split(":");
        return Math.floorMod(Integer.parseInt(hm[0]) - 6, 24) * 1000 + Integer.parseInt(hm[1]) * 1000 / 60;
    }

    public float opacity(long time, float rain, float thunder) {
        int t = Math.floorMod((int)(time % 24000L) - start, 24000);
        float f = t < rise ? (float)t / rise : t < fall ? 1 : t < end ? (float)(end - t) / (end - fall) : 0;
        float w = ((weather & 1) != 0 ? 1 - rain : 0) + ((weather & 2) != 0 ? rain - thunder : 0)
                + ((weather & 4) != 0 ? thunder : 0);
        return f * Math.min(1, Math.max(0, w));
    }
}
