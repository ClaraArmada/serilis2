import javax.imageio.ImageIO;
import java.io.*;
import java.awt.image.BufferedImage;

/** Measurements read back from the exact saved terrain-artifact-fix comparison frames. */
public class ArtifactImageMetrics {
    static String peak(String path) throws Exception {
        BufferedImage image=ImageIO.read(new File(path));
        int[] h=new int[image.getWidth()];int peak=Integer.MIN_VALUE,at=0;
        for(int x=0;x<image.getWidth();x++) {
            h[x]=-200;
            for(int y=0;y<image.getHeight();y++)if((image.getRGB(x,y)&0xffffff)!=0x9cc4e4){h[x]=899-y;break;}
            if(h[x]>peak){peak=h[x];at=x;}
        }
        return String.format("{\"x\":%d,\"z\":790,\"height\":%d,\"prominence16\":%d}",6814+at,peak,peak-Math.max(h[at-16],h[at+16]));
    }
    public static void main(String[] args) throws Exception {
        String root="build/reports/terrain-artifact-fix/";
        String json="{\"before\":"+peak(root+"before/default/section2.png")+",\"after\":"+peak(root+"after/default/section2.png")+"}";
        try(var w=new FileWriter(root+"image-metrics.json")){w.write(json);}
        System.out.println(json);
    }
}
