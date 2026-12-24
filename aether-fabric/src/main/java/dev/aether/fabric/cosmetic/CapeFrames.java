package dev.aether.fabric.cosmetic;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.w3c.dom.Node;

/** Lossless ARGB cape atlases with bounded dimensions and per-frame durations. */
public final class CapeFrames {
    private static final int MAGIC=0x41455431;
    private static final int MAX_PIXELS=4194304;
    private final BufferedImage[] frames;
    private final int[] ends;
    private int duration;

    public CapeFrames(BufferedImage image) {
        this(1);
        add(0,image,100);
    }

    private CapeFrames(int count) {
        frames=new BufferedImage[count];
        ends=new int[count];
    }

    private void add(int index,BufferedImage image,int delay) {
        frames[index]=image;
        duration+=Math.max(20,Math.min(655350,delay));
        ends[index]=duration;
    }

    public int count() { return frames.length; }
    public int pixels() { return count()*frames[0].getWidth()*frames[0].getHeight(); }
    public BufferedImage current() {
        if (frames.length==1) return frames[0];
        int t=(int)Math.floorMod(System.nanoTime()/1000000L,(long)duration);
        int i=0;
        while (t>=ends[i]) i++;
        return frames[i];
    }

    private static void check(int w,int h,int count) throws IOException {
        if (w<16 || w>1024 || h<8 || h>1024 || count<1 || count>64 || w*h*count>MAX_PIXELS)
            throw new IOException("Maximum 1024 x 1024 per frame, 64 frames and 4 MP total");
    }

    static String extension(File file) {
        String name=file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".anim.png")) return ".anim.png";
        return name.endsWith(".gif") ? ".gif" : ".png";
    }

    static CapeFrames read(File file) throws IOException {
        if (Files.size(file.toPath())>24L*1024*1024) throw new IOException("Cape file too large");
        String ext=extension(file);
        try (ImageInputStream in=ImageIO.createImageInputStream(file)) {
            if (in==null) throw new IOException("Unreadable cape");
            ImageReader r=ImageIO.getImageReadersByFormatName(ext.equals(".gif") ? "gif" : "png").next();
            try {
                r.setInput(in);
                if (ext.equals(".gif")) return gif(r);
                int w=r.getWidth(0), h=r.getHeight(0);
                if (!ext.equals(".anim.png")) {
                    check(w,h,1);
                    return new CapeFrames(r.read(0));
                }
                if (w<16 || w%2!=0 || h%(w/2)!=0) throw new IOException("Expected vertical 2:1 frames");
                int count=h/(w/2);
                check(w,w/2,count);
                BufferedImage strip=r.read(0);
                CapeFrames result=new CapeFrames(count);
                for(int i=0;i<count;i++) result.add(i,strip.getSubimage(0,i*(w/2),w,w/2),100);
                return result;
            } finally { r.dispose(); }
        } catch(RuntimeException error) { throw new IOException("Invalid cape",error); }
    }

    private static Node child(Node root,String name) {
        for(Node n=root.getFirstChild();n!=null;n=n.getNextSibling()) if (name.equals(n.getNodeName())) return n;
        return null;
    }

    private static int number(Node node,String key) {
        return Integer.parseInt(node.getAttributes().getNamedItem(key).getNodeValue());
    }

    private static BufferedImage copy(BufferedImage source) {
        BufferedImage image=new BufferedImage(source.getWidth(),source.getHeight(),BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        g.setComposite(AlphaComposite.Src);
        g.drawImage(source,0,0,null);
        g.dispose();
        return image;
    }

    // Open Capes GIFs contain a single 10x16 panel at integer pixel scale.
    // Copy it to both faces and extend edge pixels across the four narrow sides.
    private static BufferedImage panelAtlas(BufferedImage panel, int scale) {
        BufferedImage atlas = new BufferedImage(64 * scale, 32 * scale, BufferedImage.TYPE_INT_ARGB);
        int width = panel.getWidth(), height = panel.getHeight();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = panel.getRGB(x, y);
                atlas.setRGB(scale + x, scale + y, pixel);
                atlas.setRGB(12 * scale + x, scale + y, pixel);
            }
            for (int x = 0; x < scale; x++) {
                atlas.setRGB(x, scale + y, panel.getRGB(0, y));
                atlas.setRGB(11 * scale + x, scale + y, panel.getRGB(width - 1, y));
            }
        }
        for (int y = 0; y < scale; y++) {
            for (int x = 0; x < width; x++) {
                atlas.setRGB(scale + x, y, panel.getRGB(x, 0));
                atlas.setRGB(11 * scale + x, y, panel.getRGB(x, height - 1));
            }
        }
        return atlas;
    }

    private static CapeFrames gif(ImageReader r) throws IOException {
        Node screen=child(r.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0"),"LogicalScreenDescriptor");
        int w=number(screen,"logicalScreenWidth"),h=number(screen,"logicalScreenHeight");
        check(w,h,1);
        int scale = (w == 20 || w == 40) && h == (w / 10) * 16 ? w / 10 : 0;
        BufferedImage canvas=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        List<BufferedImage> images=new ArrayList<>();
        List<Integer> delays=new ArrayList<>();
        for (int i=0;;i++) {
            int fw;
            try { fw=r.getWidth(i); } catch(IndexOutOfBoundsException end) { break; }
            check(w,h,i+1);
            if (scale > 0) check(64 * scale, 32 * scale, i + 1);
            Node meta=r.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
            Node rect=child(meta,"ImageDescriptor"), control=child(meta,"GraphicControlExtension");
            int x=number(rect,"imageLeftPosition"),y=number(rect,"imageTopPosition"),fh=r.getHeight(i);
            if (x+fw>w || y+fh>h) throw new IOException("GIF frame outside canvas");
            String mode=control==null ? "none" : control.getAttributes().getNamedItem("disposalMethod").getNodeValue();
            int delay=control==null ? 0 : number(control,"delayTime")*10;
            BufferedImage before="restoreToPrevious".equals(mode) ? copy(canvas) : null;
            Graphics2D g=canvas.createGraphics();
            try {
                g.drawImage(r.read(i),x,y,null);
                images.add(scale > 0 ? panelAtlas(canvas, scale) : copy(canvas));
                delays.add(delay==0 ? 100 : delay);
                if ("restoreToBackgroundColor".equals(mode)) {
                    g.setComposite(AlphaComposite.Clear);
                    g.fillRect(x,y,fw,fh);
                }
            } finally { g.dispose(); }
            if (before!=null) canvas=before;
        }
        check(w,h,images.size());
        CapeFrames result=new CapeFrames(images.size());
        for(int i=0;i<images.size();i++) result.add(i,images.get(i),delays.get(i));
        return result;
    }

    static final class TooLarge extends IOException {}

    String encode() throws IOException {
        int w=frames[0].getWidth(),h=frames[0].getHeight();
        check(w,h,count());
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream header=new DataOutputStream(bytes);
        header.writeInt(MAGIC);
        header.writeShort(w);
        header.writeShort(h);
        header.writeShort(count());
        int[] row=new int[w];
        try (DataOutputStream data=new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(bytes)))) {
            for (int i=0;i<count();i++) {
                data.writeInt(ends[i]-(i==0 ? 0 : ends[i-1]));
                for (int y=0;y<h;y++) {
                    frames[i].getRGB(0,y,w,1,row,0,w);
                    for(int pixel:row) data.writeInt(pixel);
                }
            }
        }
        if (bytes.size()>4200000) throw new TooLarge();
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    static CapeFrames decode(String media) throws IOException {
        if (media.length()>5600000) throw new TooLarge();
        DataInputStream header=new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(media)));
        if (header.readInt()!=MAGIC) throw new IOException("Invalid cape header");
        int w=header.readUnsignedShort(),h=header.readUnsignedShort(),count=header.readUnsignedShort();
        check(w,h,count);
        CapeFrames result=new CapeFrames(count);
        int[] row=new int[w];
        try (DataInputStream data=new DataInputStream(new BufferedInputStream(new InflaterInputStream(header)))) {
            for(int i=0;i<count;i++) {
                int delay=data.readInt();
                BufferedImage frame=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
                for(int y=0;y<h;y++) {
                    for(int x=0;x<w;x++) row[x]=data.readInt();
                    frame.setRGB(0,y,w,1,row,0,w);
                }
                result.add(i,frame,delay);
            }
            if (data.read()!=-1) throw new IOException("Unexpected cape data");
        }
        return result;
    }
}
