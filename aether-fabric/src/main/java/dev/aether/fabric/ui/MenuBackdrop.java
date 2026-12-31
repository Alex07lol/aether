package dev.aether.fabric.ui;

import dev.aether.fabric.studio.StudioExporter;
import java.awt.image.*;
import java.io.*;
import javax.imageio.ImageIO;

/** One bounded frame handoff. All texture work stays on the render thread. */
final class MenuBackdrop {
    volatile BufferedImage frame;
    private volatile boolean closed;
    private volatile Process process;
    private Thread worker;

    void start(File game, Appearance a, BufferedImage fallback) {
        if (a.background.isEmpty() && a.blur==0) return;
        worker=new Thread(() -> {
            try {
                File source=new File(a.background);
                if (!a.background.isEmpty() && source.isFile()) {
                    if (a.background.toLowerCase(java.util.Locale.ROOT).matches(".*[.](mp4|webm|mov|mkv|avi)$")) {
                        video(game,source,a);
                        return;
                    }
                    BufferedImage image=ImageIO.read(source);
                    if (image!=null) {
                        double ratio=Math.min(1,1920.0/Math.max(image.getWidth(),image.getHeight()));
                        fallbackImage(image,ratio,a);
                        return;
                    }
                }
                fallbackImage(fallback,1,a);
            } catch (IOException | RuntimeException ignored) {
                // Built-in artwork remains mounted if a selected file becomes unavailable.
            } catch(InterruptedException stopped){Thread.currentThread().interrupt();}
        },"Aether-Menu-Backdrop");
        worker.setDaemon(true);
        worker.start();
    }

    private void fallbackImage(BufferedImage src,double ratio,Appearance a) {
        BufferedImage image=new BufferedImage(Math.max(1,(int)(src.getWidth()*ratio)),Math.max(1,(int)(src.getHeight()*ratio)),BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g=image.createGraphics();
        g.drawImage(src,0,0,image.getWidth(),image.getHeight(),null);
        g.dispose();
        if(a.blur>0) {
            int n=a.blur*2+1;
            float[] weights=new float[n];
            java.util.Arrays.fill(weights,1f/n);
            for(int pass=0;pass<a.quality && !closed;pass++){
                for(Kernel kernel:new Kernel[]{new Kernel(n,1,weights),new Kernel(1,n,weights)})
                    image=new ConvolveOp(kernel,ConvolveOp.EDGE_NO_OP,null).filter(image,null);
            }
        }
        if(!closed) frame=image;
    }

    private void video(File game,File source,Appearance a) throws IOException,InterruptedException {
        String ff=StudioExporter.findFfmpeg(game);
        if(ff==null || closed) return;
        String vf="fps=12,scale=960:540:force_original_aspect_ratio=increase,crop=960:540";
        if(a.blur>0) vf+=",boxblur="+a.blur+":"+a.quality;
        Process p=new ProcessBuilder(ff,"-nostdin","-v","quiet","-stream_loop","-1","-i",source.getAbsolutePath(),
            "-an","-vf",vf,"-f","rawvideo","-pix_fmt","bgr24","pipe:1").start();
        process=p;
        try(DataInputStream in=new DataInputStream(p.getInputStream())){
            while(!closed){
                if(frame!=null){Thread.sleep(25);continue;}
                BufferedImage next=new BufferedImage(960,540,BufferedImage.TYPE_3BYTE_BGR);
                in.readFully(((DataBufferByte)next.getRaster().getDataBuffer()).getData());
                frame=next;
                if (a.duration == 0) break;
                Thread.sleep(83);
            }
        } finally { p.destroyForcibly(); }
    }

    void close(){
        closed=true;
        if(worker!=null) worker.interrupt();
        Process p=process;
        if(p!=null) p.destroyForcibly();
        frame=null;
    }
}
