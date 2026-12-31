package dev.aether.fabric.studio.preview;

import dev.aether.fabric.studio.StudioExporter;
import java.awt.image.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded, serial FFmpeg work shared between the library, editor and Blur. */
public final class StudioMedia {
    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,
        new ArrayBlockingQueue<Runnable>(4), r -> {
            Thread t=new Thread(r,"Aether-Studio-Previews");
            t.setDaemon(true);
            return t;
        });
    private static final Map<String,List<BufferedImage>> cache = new LinkedHashMap<>(16,.75f,true);
    private static final Set<String> pending=new HashSet<>();
    private static final AtomicInteger revision=new AtomicInteger();
    private StudioMedia() {}
    public static int version(){return revision.get();}

    public static synchronized BufferedImage image(File game,File source,boolean audio,int index) {
        if(source==null || !source.isFile()) return null;
        String key=source.getAbsolutePath()+"#"+source.lastModified()+"/"+audio;
        List<BufferedImage> frames=cache.get(key);
        if(frames!=null) return frames.isEmpty()?null:frames.get(Math.floorMod(index,frames.size()));
        if(!pending.add(key)) return null;
        try {
            WORK.execute(() -> {
                List<BufferedImage> result=Collections.emptyList();
                try {
                    if (!audio && source.getName().endsWith(".aethervid")) result=legacy(source);
                    else {
                        String ff=StudioExporter.findFfmpeg(game);
                        if(ff!=null) result=decode(ff,source,audio);
                    }
                } catch(IOException | RuntimeException ignored) {
                    // Silent recordings and missing codecs leave the static thumbnail in place.
                } catch(InterruptedException e){Thread.currentThread().interrupt();}
                finally {
                    synchronized(StudioMedia.class){
                        pending.remove(key);
                        cache.put(key,result);
                        if(cache.size()>6) cache.remove(cache.keySet().iterator().next());
                        revision.incrementAndGet();
                    }
                }
            });
        } catch(RejectedExecutionException busy){pending.remove(key);}
        return null;
    }

    static List<BufferedImage> legacy(File file) throws IOException {
        List<BufferedImage> frames=new ArrayList<>();
        try(RandomAccessFile in=new RandomAccessFile(file,"r")){
            if(in.readInt()!=0x41455456 || in.readUnsignedShort()!=1) return frames;
            long next=-1;
            for(int i=0;i<1000 && frames.size()<12 && in.getFilePointer()+12<=in.length();i++){
                long time=in.readLong();
                int length=in.readInt();
                if(length<=0 || length>4194304 || length>in.length()-in.getFilePointer()) break;
                if(time<next){in.seek(in.getFilePointer()+length);continue;}
                byte[] jpg=new byte[length];
                in.readFully(jpg);
                BufferedImage src=javax.imageio.ImageIO.read(new ByteArrayInputStream(jpg));
                if(src==null) break;
                BufferedImage image=new BufferedImage(240,135,BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics g=image.getGraphics();
                g.drawImage(src,0,0,240,135,null);
                g.dispose();
                frames.add(image);
                next=time+200;
            }
        }
        return frames;
    }

    static List<BufferedImage> decode(String ff,File source,boolean audio) throws IOException,InterruptedException {
        int w=audio?960:240,h=audio?20:135,count=audio?1:12;
        File raw=File.createTempFile("aether-preview-",".raw");
        Process process=null;
        try {
            List<String> args=new ArrayList<>(Arrays.asList(ff,"-nostdin","-y","-v","quiet","-threads","2","-i",source.getAbsolutePath()));
            if(audio) Collections.addAll(args,"-filter_complex","[0:a:0]aformat=channel_layouts=mono,aresample=2000,showwavespic=s=960x20:colors=0x69bde8[wave]","-map","[wave]");
            else Collections.addAll(args,"-an","-vf","fps=5:start_time=0,scale=240:135:force_original_aspect_ratio=decrease,pad=240:135:(ow-iw)/2:(oh-ih)/2");
            Collections.addAll(args,"-frames:v",""+count,"-threads","1","-pix_fmt","bgr24","-f","rawvideo",raw.getAbsolutePath());
            process=new ProcessBuilder(args).start();
            if(!process.waitFor(audio?25:8,TimeUnit.SECONDS) || process.exitValue()!=0) return Collections.emptyList();
            List<BufferedImage> result=new ArrayList<>();
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(raw)))){
                for(int i=0;i<count && (long)(i+1)*w*h*3<=raw.length();i++){
                    BufferedImage b=new BufferedImage(w,h,BufferedImage.TYPE_3BYTE_BGR);
                    in.readFully(((DataBufferByte)b.getRaster().getDataBuffer()).getData());
                    result.add(b);
                }
            }
            return result;
        } finally {
            if(process!=null && process.isAlive()) process.destroyForcibly();
            Files.deleteIfExists(raw.toPath());
        }
    }
}
