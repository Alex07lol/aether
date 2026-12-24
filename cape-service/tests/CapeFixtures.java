import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Random;
import javax.imageio.*;
import javax.imageio.metadata.*;
import javax.imageio.stream.ImageOutputStream;

class CapeFixtures {
    static BufferedImage frame(int size,int i) {
        BufferedImage atlas=new BufferedImage(size,size/2,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=atlas.createGraphics();
        g.scale(size/64.0,size/64.0);
        g.setColor(new Color(0x132345));
        g.fillRect(0,0,22,17);
        Color[] colors={Color.CYAN,Color.MAGENTA,Color.ORANGE,Color.GREEN};
        for (int x:new int[]{1,12}) {
            g.setPaint(new GradientPaint(x,1,new Color(0x131735),x+10,17,colors[i]));
            g.fillRect(x,1,10,16);
            g.setColor(Color.WHITE);
            g.fillPolygon(new int[]{x+5,x+9,x+5,x+1},new int[]{2+i*3,5+i*3,8+i*3,5+i*3},4);
        }
        g.dispose();
        return atlas;
    }

    public static void main(String[] args) throws Exception {
        File root=new File(args[0]);
        root.mkdirs();
        BufferedImage hd=frame(1024,2);
        Random r=new Random(712);
        for (int y=0;y<272;y++) for (int x=0;x<352;x++)
            hd.setRGB(x,y,hd.getRGB(x,y)^r.nextInt(0x101010));
        ImageIO.write(hd,"png",new File(root,"Detail.png"));
        BufferedImage strip=new BufferedImage(512,1024,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=strip.createGraphics();
        for (int i=0;i<4;i++) g.drawImage(frame(512,i),0,i*256,null);
        g.dispose();
        ImageIO.write(strip,"png",new File(root,"Glow.anim.png"));
        ImageWriter writer=ImageIO.getImageWritersByFormatName("gif").next();
        try (ImageOutputStream stream=ImageIO.createImageOutputStream(new File(root,"Pulse.gif"))) {
            writer.setOutput(stream);
            writer.prepareWriteSequence(null);
            for(int i=0;i<4;i++){
                BufferedImage image=frame(512,i);
                ImageWriteParam params=writer.getDefaultWriteParam();
                IIOMetadata meta=writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image),params);
                String format=meta.getNativeMetadataFormatName();
                IIOMetadataNode tree=(IIOMetadataNode)meta.getAsTree(format);
                IIOMetadataNode control=(IIOMetadataNode)tree.getElementsByTagName("GraphicControlExtension").item(0);
                control.setAttribute("delayTime",Integer.toString(20+i*5));
                meta.setFromTree(format,tree);
                writer.writeToSequence(new IIOImage(image,null,meta),params);
            }
            writer.endWriteSequence();
        } finally { writer.dispose(); }
    }
}
