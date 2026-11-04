import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;

/** Fixed physical crops for morphological reference comparisons, not a reconstruction of a named real range.
 * Args: seed centreX centreZ outDirectory. Regional views use LoD heights; the 4-block view uses exact columns.
 * Neutral relief is separated from actual schematic material masks so snow/colour cannot hide shape. */
public class MountainReferenceStudy {
    static int rgb(double r, double g, double b) {
        return (int)Math.clamp(r,0,255)<<16 | (int)Math.clamp(g,0,255)<<8 | (int)Math.clamp(b,0,255);
    }
    public static void main(String[] args) throws Exception {
        long seed=Long.parseLong(args[0]); boolean scout=args[1].equals("scout");
        int cx=scout?0:Integer.parseInt(args[1]), cz=scout?0:Integer.parseInt(args[2]);
        Path out=Path.of(args[3]); Files.createDirectories(out);
        var t=new TectonicTerrain(seed,63,new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,32768,2),4);
        var climate=new ClimateModel(t,63); var sections=new TerrainSections(t,climate,63);
        if(scout) {
            double best=-1; int candidates=0;
            for(int iz=1;iz<15;iz++) for(int ix=0;ix<32;ix++) {
                int x=-15872+ix*1024,z=-7680+iz*1024; int[] centre=t.lodColumnAt(x,z);
                if(centre[0]<180||centre[1]>centre[0])continue;
                int lo=centre[0],hi=centre[0]; boolean dry=true;
                for(int dz=-512;dz<=512;dz+=512)for(int dx=-512;dx<=512;dx+=512) {
                    int[] c=t.lodColumnAt(t.shape().canonicalX(x+dx),z+dz);
                    dry &= c[0]>73&&c[1]<=c[0]; lo=Math.min(lo,c[0]);hi=Math.max(hi,c[0]);
                }
                if(!dry||hi-lo<80)continue;
                candidates++; double score=lo*3.0+hi-lo;
                if(score>best){best=score;cx=x;cz=z;}
            }
            String selection=String.format(Locale.ROOT,"{\"scoutCentres\":448,\"eligibleCentres\":%d,\"centreX\":%d,\"centreZ\":%d,\"found\":%s,\"criterion\":\"centre above 180; 9 probes at offsets -512/0/512 dry and above 73; relief at least 80; maximize 3*minimumHeight+relief\"}",candidates,cx,cz,best>=0);
            Files.writeString(out.resolve("selection.json"),selection);
            if(best<0){System.out.println(selection);return;}
        }
        StringBuilder metrics=new StringBuilder(String.format(Locale.ROOT,"{\"seed\":\"%d\",\"centreX\":%d,\"centreZ\":%d,\"width\":32768,\"verticalScale\":4,\"views\":[",seed,cx,cz));
        int n=128;
        for(int bpp:new int[]{64,16,4}) {
            int[] heights=new int[n*n], water=new int[n*n], materials=new int[n*n]; boolean[] valid=new boolean[n*n];
            int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE,wet=0,count=0,land=0; double humid=0,temp=0;
            long start=System.nanoTime();
            for(int z=0;z<n;z++) for(int x=0;x<n;x++) {
                int px=t.shape().canonicalX(cx+(x-n/2)*bpp),pz=cz+(z-n/2)*bpp,i=z*n+x;
                if(!t.shape().contains(px,pz)) continue;
                int[] column=bpp==4?t.columnAt(px,pz):t.lodColumnAt(px,pz);
                valid[i]=true; heights[i]=column[0];water[i]=column[1]; count++;
                min=Math.min(min,column[0]);max=Math.max(max,column[0]);
                if(column[1]>column[0])wet++;
                if(column[0]>=63){land++;humid+=climate.humidity(px,pz);temp+=climate.temperature(px,pz,column[0]);}
                // Material values use the shared profile path and the actual sampling spacing.
                materials[i]=sections.profile(px,pz,column[0],column[1],bpp).surfaceMaterial();
            }
            BufferedImage relief=new BufferedImage(n,n,BufferedImage.TYPE_INT_RGB), surface=new BufferedImage(n,n,BufferedImage.TYPE_INT_RGB);
            for(int z=0;z<n;z++) for(int x=0;x<n;x++) {
                int i=z*n+x;
                if(!valid[i]){relief.setRGB(x,z,0x252b31);surface.setRGB(x,z,0x252b31);continue;}
                double dx=x>0&&valid[i-1]?(heights[i]-heights[i-1])/(double)bpp:0;
                double dz=z>0&&valid[i-n]?(heights[i]-heights[i-n])/(double)bpp:0;
                double shade=Math.clamp(0.85+0.65*(dx+dz),0.25,1.4);
                double heightTone=95+70*Math.clamp((heights[i]-63)/1000.0,0,1);
                relief.setRGB(x,z,water[i]>heights[i]?0x325572:rgb(heightTone*shade,heightTone*shade,heightTone*shade));
                int base=switch(Material.kind(materials[i])) {
                    case WATER -> 0x24558b;
                    case SNOW,FIRN,PACKED_ICE,ICE -> 0xe8eef2;
                    case SOIL -> 0x91826a; case SAND -> 0xc7b386;
                    default -> 0x777a78;
                };
                surface.setRGB(x,z,rgb((base>>16&255)*shade,(base>>8&255)*shade,(base&255)*shade));
            }
            ImageIO.write(relief,"png",out.resolve("relief-"+bpp+".png").toFile());
            ImageIO.write(surface,"png",out.resolve("surface-"+bpp+".png").toFile());
            if(bpp!=64)metrics.append(',');
            metrics.append(String.format(Locale.ROOT,"{\"bpp\":%d,\"pixels\":128,\"spanBlocks\":%d,\"sampling\":\"%s\",\"validSamples\":%d,\"wetSamples\":%d,\"minHeight\":%d,\"maxHeight\":%d,\"landMeanHumidity\":%.4f,\"landMeanTemperature\":%.3f,\"seconds\":%.3f}",
                    bpp,n*bpp,bpp==4?"exact-column-height/shared-profile":"lod-height/shared-profile",count,wet,min,max,land==0?0:humid/land,land==0?0:temp/land,(System.nanoTime()-start)/1e9));
        }
        metrics.append("]}");Files.writeString(out.resolve("metrics.json"),metrics);System.out.println(metrics);
    }
}
