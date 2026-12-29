from pathlib import Path
import subprocess, shutil, tempfile
root=Path(__file__).resolve().parents[1]
fabric=root.parent/'aether-fabric/src/main'
src=fabric/'java/dev/aether/fabric'
resources=fabric/'resources'
dest=root/'crates/mako-client/assets/aether'
dest.mkdir(parents=True,exist_ok=True)
for name in ('OFL.txt','Inter-Medium.ttf','Inter-SemiBold.ttf'):
    shutil.copyfile(resources/'assets/aether/fonts'/name,dest/name)
shutil.copyfile(resources/'assets/aether/menu/mountain-night.png',dest/'mountain-night.png')
menu=(src/'ui/MenuArt.java').read_text()
menu=menu[menu.index('import java.'):menu.index('import net.')]+menu[menu.index('final class MenuArt'):menu.index('    void clear()')]+menu[menu.index('    static BufferedImage reduce('):]
ward=(src/'ui/WardrobeArt.java').read_text().split('final class WardrobeArt')[1]
ward=ward.replace('int finish()', 'BufferedImage finish()').replace('MenuArt.upload(canvas)','canvas')
patterns=(src/'cosmetic/CapePatterns.java').read_text().split('final class CapePatterns')[1]
mods=(src/'ui/AetherModsScreen.java').read_text(encoding='utf8')
icon=mods[mods.index('    private void icon('):mods.index('    private static void text(')]
icon=icon.replace('private void icon','static void icon').replace('AbstractModule module','String name')
icon=icon.replace('String name = module.metadata().name().toLowerCase(Locale.ROOT);','')
code=r'''
    static BufferedImage sheet=new BufferedImage(1024,1024,BufferedImage.TYPE_INT_ARGB);
    static Graphics2D out=sheet.createGraphics();
    static void put(int x,int y,BufferedImage img){out.drawImage(img,x,y,null);}
    static void button(Style s,String label,int x,int y,int w,int h,float scale){
        for(int i=0;i<2;i++) put(x,y+i*(h+2),paint(s,label,null,i==1,w,h,scale));
    }
    static void save(BufferedImage img,String name)throws Exception{
        javax.imageio.ImageIO.write(img,"png",new java.io.File(name+".png"));
    }
    public static void main(String[] args)throws Exception{
        button(Style.MAIN,"Singleplayer",0,0,432,60,2);
        button(Style.MAIN,"Multiplayer",436,0,432,60,2);
        int x=0;
        for(Style s:new Style[]{Style.MODS,Style.PACKS,Style.GEAR,Style.CAPE,Style.CLOSE,Style.STUDIO}){
            int n=s==Style.CAPE||s==Style.CLOSE?52:60;
            button(s,"",x,128,n,n,2);x+=64;
        }
        button(Style.ACCOUNT,"",384,128,188,52,2);
        put(580,128,paint(Style.BRAND,"AETHER",null,false,400,52,2));
        put(580,184,paint(Style.FOOTER,"Aether Client (0.1.0/master)",null,false,234,32,2));
        put(580,220,paint(Style.FOOTER,"Copyright Mojang AB. Do not distribute!",null,false,340,32,2));
        put(0,258,paint(Style.TRAY,"",null,false,316,116,2));
        x=320;
        for(Style s:new Style[]{Style.CAPE,Style.MODS,Style.STUDIO}){button(s,"",x,258,84,84,3);x+=88;}
        BufferedImage logo=javax.imageio.ImageIO.read(MenuArt.class.getResourceAsStream("/assets/aether/menu/aether-emblem.png"));
        int l=logo.getWidth(),r=0,t=logo.getHeight(),b=0;
        for(int j=0;j<logo.getHeight();j++)for(int i=0;i<logo.getWidth();i++)if((logo.getRGB(i,j)>>>24)>=16){
            l=Math.min(l,i);r=Math.max(r,i);t=Math.min(t,j);b=Math.max(b,j);
        }
        int w=r-l+5,h=b-t+5;
        put(744,260,reduce(logo.getSubimage(l-2,t-2,w,h),264,Math.round(264f*h/w)));
        System.out.println("Emblem height at 264 = "+Math.round(264f*h/w));
        WardrobeArt panel=new WardrobeArt(2,712,388);
        int i=0;
        for(String id:"midnight crimson void frost aurora relic pixel".split(" ")){
            BufferedImage atlas=CapePatterns.atlas(id);
            save(reduce(atlas,64,32),id);
            save(reduce(atlas.getSubimage(16,16,160,256),150,240),id+"-hd");
            panel.banner(atlas,14+48*i++,13,false);
        }
        panel.icon(330,170,0);
        put(0,448,panel.finish());
        for(i=0;i<3;i++)put(i*150,842,paint(Style.FOOTER,new String[]{"Cosmetics","Mods","Studio"}[i],null,false,i==0?136:104,32,2));
        for(String type:"fps hit clock sky fire zoom sound block keystrokes cps armor potion coordinates sprint freelook default".split(" ")){
            BufferedImage symbol=new BufferedImage(96,96,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=symbol.createGraphics();
            g.scale(4,4);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            icon(g,type,12,12,0xffffffff);
            g.dispose();
            save(symbol,"mod-"+type);
        }
        save(sheet,"controls");
    }
'''
with tempfile.TemporaryDirectory(dir=root/'target') as temp:
    path=Path(temp)/'MenuArt.java'
    path.write_text('import java.awt.*; import java.awt.geom.*; import java.util.Random;\n'+menu.rstrip()[:-1]+icon+code+'\n}\nfinal class WardrobeArt'+ward+'\nfinal class CapePatterns'+patterns)
    subprocess.run(['javac','-d',temp,str(path)], check=True)
    import os
    subprocess.run(['java','-Djava.awt.headless=true','-cp',temp+os.pathsep+str(resources),'MenuArt'],cwd=dest,check=True)

