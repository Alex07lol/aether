package dev.aether.fabric.studio.audio;

import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.*;

public final class RecordingAudioTest {
    private static TargetDataLine fake(boolean stereo, CountDownLatch reads, AtomicInteger closed) {
        AudioFormat format = new AudioFormat(stereo ? 48000 : 44100, 16, stereo ? 2 : 1, true, false);
        return (TargetDataLine)Proxy.newProxyInstance(RecordingAudioTest.class.getClassLoader(),
                new Class<?>[]{TargetDataLine.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getFormat": return format;
                case "start": return null;
                case "close": closed.incrementAndGet(); return null;
                case "available": return 1024;
                case "read":
                    Thread.sleep(2);
                    reads.countDown();
                    return args[2];
                default: throw new AssertionError(method.getName());
            }
        });
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("aether-audio-test");
        Path video = dir.resolve("original.mp4");
        byte[] original = {1,2,3};
        Files.write(video, original);
        AtomicInteger opened = new AtomicInteger(), closed = new AtomicInteger();
        CountDownLatch desktop = new CountDownLatch(1), mic = new CountDownLatch(1);
        RecordingAudio.Devices devices = (name, stereo) -> {
            opened.incrementAndGet();
            if (!(stereo ? "monitor" : "input").equals(name)) throw new AssertionError("wrong source");
            return fake(stereo, stereo ? desktop : mic, closed);
        };
        RecordingAudio audio = new RecordingAudio("unused", video.toFile(), null, null, devices);
        audio.finish(false, 0, 60);
        if (opened.get() != 0) throw new AssertionError("not opt-in");
        audio = new RecordingAudio(dir.resolve("missing-ffmpeg").toString(),video.toFile(),"monitor","input",devices);
        try {
            if (!desktop.await(3,TimeUnit.SECONDS) || !mic.await(3,TimeUnit.SECONDS)
                    || !" SYS MIC".equals(audio.status())) throw new AssertionError("separate capture");
        } finally {
            audio.stop();
            audio.finish(true, 60, 60);
        }
        if (opened.get()!=2 || closed.get()!=2 || !audio.status().isEmpty()) throw new AssertionError("lifecycle");
        if (!Arrays.equals(Files.readAllBytes(video), original)) throw new AssertionError("original changed");
        try (java.util.stream.Stream<Path> items = Files.list(dir)) {
            if (items.count()!=1) throw new AssertionError("temp files");
        }
        List<String> cmd = new ArrayList<>();
        RecordingAudio.input(cmd, video, new AudioFormat(44100,16,1,true,false));
        RecordingAudio.output(cmd,1,"Microphone",125);
        if (!cmd.equals(Arrays.asList("-f","s16le","-ar","44100","-ac","1","-i",video.toString(),
                "-map","2:a:0","-filter:a:1","adelay=125:all=1,apad","-metadata:s:a:1","handler_name=Microphone")))
            throw new AssertionError(cmd);
        Files.delete(video);
        Files.delete(dir);
    }
}
