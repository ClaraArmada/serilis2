import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.*;

/** Paired legacy/current base-relief crops at identical physical coordinates; no claim of final block materials. */
public class MountainScaleStudy {
    public static void main(String[] args) throws Exception {
        Path out=Path.of(args[0]); Files.createDirectories(out);
        StringBuilder rows=new StringBuilder();
        StringBuilder json=new StringBuilder("{\"seed\":42,\"sampler\":\"baseHeight (before erosion/hydrology/materials)\",\"samples\":[");
        boolean first=true;
        for(int width:new int[]{32768,131072,1048576,40_000_000}) {
            WorldShape shape=WorldShape.planet(width); var scales=WorldScales.forShape(shape);
            double span=Math.min(width/2.0,8192*scales.mountainFactor());
            double cx=-15118.0/32768*width,cz=5681.0/32768*width;
            rows.append("<tr><td>").append(width).append(" blocks<br>ridge wavelength ")
                    .append(String.format(Locale.ROOT,"%.0f m<br>massif wavelength %.0f m<br>crop %.0f m",scales.mountain(340),scales.massif(1100),span)).append("</td>");
            for(int revision=0;revision<=1;revision++) {
                var t=new TectonicTerrain(42,63,shape,4,0,0,revision);
                int n=160; double[] heights=new double[n*n]; long start=System.nanoTime();
                double slope=0,min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
                for(int z=0;z<n;z++) for(int x=0;x<n;x++) {
                    double px=cx+(x+0.5-n/2.0)*span/n,pz=cz+(z+0.5-n/2.0)*span/n;
                    double h=t.baseHeight(px,pz); heights[z*n+x]=h; min=Math.min(min,h);max=Math.max(max,h);
                    if(x>0) slope+=Math.abs(h-heights[z*n+x-1])/(span/n);
                }
                var image=new BufferedImage(n,n,BufferedImage.TYPE_INT_RGB);
                for(int z=0;z<n;z++) for(int x=0;x<n;x++) {
                    double h=heights[z*n+x],left=heights[z*n+Math.max(0,x-1)],up=heights[Math.max(0,z-1)*n+x];
                    double shade=Math.clamp(0.72+(left-h+up-h)/(span/n)*0.4,0.25,1.15);
                    int c=(int)Math.clamp((110+(h-63)*0.16)*shade,20,245);
                    image.setRGB(x,z,h<63?0x245778:c<<16|c<<8|c);
                }
                String name=width+"-r"+revision+".png";ImageIO.write(image,"png",out.resolve(name).toFile());
                double ms=(System.nanoTime()-start)/1e6;
                if(!first)json.append(',');first=false;
                json.append(String.format(Locale.ROOT,"{\"width\":%d,\"revision\":%d,\"span\":%.1f,\"min\":%.3f,\"max\":%.3f,\"meanHorizontalSlope\":%.6f,\"milliseconds\":%.2f}",
                        width,revision,span,min,max,slope/(n*(n-1)),ms));
                rows.append("<td><img src='").append(name).append("'><br>revision ").append(revision).append("</td>");
            }
            rows.append("</tr>");
        }
        json.append("]}"); Files.writeString(out.resolve("mountain-scales.json"),json);
        Files.writeString(out.resolve("index.html"),"<!doctype html><meta charset='utf-8'><title>Mountain width study</title><style>body{background:#182027;color:#eee;font:16px system-ui;padding:30px}table{border-spacing:16px}td{vertical-align:top}img{width:320px;image-rendering:pixelated}p{max-width:850px}</style><h1>Mountain width study</h1><p>Seed 42. Each row compares the same coordinates, crop and vertical scale. Left: legacy fixed ridge widths. Right: progressively broader mountain groups. These are neutral base-relief previews before erosion, hydrology and materials. The crop follows the same normalized coastal highland; ocean in a crop is real sampled ocean, not invented terrain. Wavelengths describe generator inputs, not measured summit separation or a geological calibration.</p><table><tr><th>Circumference</th><th>Legacy</th><th>Current</th></tr>"+rows+"</table>");
        System.out.println(json);
    }
}
