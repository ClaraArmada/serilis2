import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.lang.reflect.*;

public class ArtifactProbe {
    static Object call(Object object, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = object.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(object, args);
    }
    public static void main(String[] args) throws Exception {
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63,
                new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,32768,2),4,1);
        TerrainSections ts = new TerrainSections(t,new ClimateModel(t,63),63);
        int peakX = 0, peak = Integer.MIN_VALUE;
        for (int x=6814;x<7582;x++) {
            int h=t.heightAt(x,790);
            if(h>peak) {peak=h;peakX=x;}
        }
        System.out.println("peak="+peakX+",790 height="+peak);
        java.awt.image.BufferedImage section=javax.imageio.ImageIO.read(new java.io.File("build/reports/terrain-artifact-fix/before/default/section2.png"));
        int imagePeak=0,imageX=0;
        for(int x=0;x<section.getWidth();x++)for(int row=0;row<section.getHeight();row++)if((section.getRGB(x,row)&0xffffff)!=0x9cc4e4){
            int y=899-row;if(y>imagePeak){imagePeak=y;imageX=6814+x;}break;
        }
        System.out.println("imagePeak="+imageX+",790 height="+imagePeak+" current="+t.heightAt(imageX,790));
        System.out.println("x,base,broad,eroded,final,gx,gz");
        for(int x=peakX-64;x<=peakX+64;x+=4) {
            Object sample=call(t,"sampleParts",new Class<?>[]{double.class,double.class},(double)x,790.0);
            double[] flow=(double[])call(t,"flowGradient",new Class<?>[]{double.class,double.class},(double)x,790.0);
            System.out.printf("%d,%.2f,%.2f,%.2f,%d,%.4f,%.4f%n",x,t.baseHeight(x,790),
                    (double)call(sample,"broad",new Class<?>[]{}),
                    (double)call(t,"erodedSample",new Class<?>[]{double.class,double.class},(double)x,790.0),t.heightAt(x,790),flow[0],flow[1]);
        }
        for(int z=758;z<=822;z+=8) System.out.println("alongZ "+z+" "+t.heightAt(peakX,z));
        java.awt.image.BufferedImage old=javax.imageio.ImageIO.read(new java.io.File("build/reports/terrain-artifact-fix/before/default/map0.png"));
        for(int z=0;z<512;z++) {
            int run=0;
            for(int x=1;x<512;x++) {
                int a=old.getRGB(x,z),b=z>0?old.getRGB(x,z-1):a;
                int d=Math.abs((a>>16&255)-(b>>16&255))+Math.abs((a>>8&255)-(b>>8&255))+Math.abs((a&255)-(b&255));
                if(d>90)run++;else run=0;
                if(run==40)System.out.println("edge row="+(z-1168)+" x="+(x-9600));
            }
        }
        System.out.println("material,fields around river map");
        for(int z=-1040;z<=-960;z+=8) {
            for(int x=9840;x<=9920;x+=8) {
                double[] f=(double[])call(ts.geology(),"fields",new Class<?>[]{double.class,double.class},(double)x,(double)z);
                Object s=call(ts.geology(),"setting",new Class<?>[]{double.class,double.class,double[].class},(double)x,(double)z,f);
                ColumnProfile c=ts.column(x,z);
                System.out.printf("%d,%d h=%d m=%d province=%s datum=%.1f collision=%.3f arc=%.3f fault=%.4f%n",x,z,c.height(),c.surfaceMaterial(),
                        call(s,"province",new Class<?>[]{}), (double)call(s,"datum",new Class<?>[]{}),
                        (double)call(s,"collision",new Class<?>[]{}),(double)call(s,"arc",new Class<?>[]{}),f[4]);
            }
        }
    }
}
