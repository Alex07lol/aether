package dev.aether.fabric.graphics;

import static dev.aether.fabric.graphics.VideoProfile.Option.*;
import java.nio.file.*;

public final class VideoProfileTest {
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("video-profile");
        VideoProfile.load(dir.toFile());
        if (VideoProfile.configured || SCALE.get()!=100) throw new AssertionError();
        SCALE.set(25);
        if (VideoProfile.scale(80,1280,720)!=25) throw new AssertionError();
        DISTANCE.set(700); HEIGHT.set(-200); TREES.set(2);
        VideoProfile.configured=true;
        VideoProfile.save();
        SCALE.set(100); TREES.set(0);
        VideoProfile.load(dir.toFile());
        if (SCALE.get()!=25 || TREES.get()!=2 || DISTANCE.get()!=500 || HEIGHT.get()!=-64 || !VideoProfile.configured)
            throw new AssertionError();
        Files.delete(dir.resolve("config/aether-video.properties"));
        Files.delete(dir.resolve("config"));
        Files.delete(dir);
    }
}
