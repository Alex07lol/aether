package dev.aether.fabric.studio.preview;

import java.io.File;
import java.nio.file.Files;

/** Integration check with synthetic frames and a short test tone. */
public final class StudioMediaTest {
    public static void main(String[] args) throws Exception {
        File file=Files.createTempFile("studio inputs ", ".mp4").toFile();
        try {
            Process p=new ProcessBuilder("ffmpeg","-v","error","-y","-f","lavfi","-i","testsrc2=size=320x180:rate=30",
                "-f","lavfi","-i","sine=frequency=440","-t","3","-c:v","libx264","-threads","1",file.getPath()).inheritIO().start();
            if(p.waitFor()!=0) throw new AssertionError("Fixture");
            java.util.List<java.awt.image.BufferedImage> clip=StudioMedia.decode("ffmpeg",file,false);
            if(clip.size()!=12 || clip.get(0).getWidth()!=240) throw new AssertionError("Hover preview");
            java.util.List<java.awt.image.BufferedImage> wave=StudioMedia.decode("ffmpeg",file,true);
            if(wave.size()!=1 || wave.get(0).getHeight()!=20) throw new AssertionError("Waveform");
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(clip.get(0),"jpg",bytes);
            try(java.io.DataOutputStream out = new java.io.DataOutputStream(new java.io.FileOutputStream(file))){
                out.writeInt(0x41455456);
                out.writeShort(1);
                for(int i=0;i<20;i++){
                    out.writeLong(i*50);
                    out.writeInt(bytes.size());
                    bytes.writeTo(out);
                }
            }
            if(StudioMedia.legacy(file).size()!=5) throw new AssertionError("Legacy sample spacing");
            System.out.println("StudioMediaTest passed");
        } finally { Files.deleteIfExists(file.toPath()); }
    }
}
