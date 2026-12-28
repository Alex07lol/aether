package dev.aether.fabric.studio.audio;

import java.io.IOException;
import java.util.Arrays;

public final class GameStreamTest {
    public static void main(String[] args) throws Exception {
        String game = "{\"index\":7,\"properties\":{\"application.process.id\":\"105\"}}";
        String other = game.replace("105","1050").replace(":7",":15");
        int id = GameStream.find("[" + other + "," + game + "]","105");
        if (id != 7 || !Arrays.asList(GameStream.command(id)).contains("--monitor-stream=7"))
            throw new AssertionError("process-specific input");
        for (String json : new String[]{"[]", "[" + other + "]", "[" + game + "," + game + "]"}) {
            try { GameStream.find(json,"105"); throw new AssertionError("unsafe fallback"); }
            catch (IOException expected) { }
        }
    }
}
