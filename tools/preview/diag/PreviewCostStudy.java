import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.preview.ProgressivePreview;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Actual creation-preview sample path, run cold in separate processes for each scheduling/resolution choice. */
public class PreviewCostStudy {
    public static void main(String[] args)throws Exception {
        boolean progressive=Boolean.parseBoolean(args[0]);int width=Integer.parseInt(args[1]),height=width/2;
        Path out=Path.of(args[2]);Files.createDirectories(out);
        var shape=new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,32768,2);
        var terrain=new TectonicTerrain(6349830439679693665L,63,shape,4,1,1,2);
        var climate=args.length>3?new ClimateModel(terrain,63,Integer.parseInt(args[3])):new ClimateModel(terrain,63);
        var sections=new TerrainSections(terrain,climate,63,args.length>4?Integer.parseInt(args[4]):0);
        int[] heights=new int[width*height],water=new int[heights.length],materials=new int[heights.length];
        float[] temps=new float[heights.length],humidity=new float[heights.length],wx=new float[heights.length],wz=new float[heights.length];
        LongAdder hc=new LongAdder(),pc=new LongAdder(),cc=new LongAdder(),count=new LongAdder();
        double bpp=32768.0/width;
        var workers=Executors.newFixedThreadPool(2);long start=System.nanoTime();
        var job=new ProgressivePreview(width,height,2,workers,()->false,(x,z)->{
            int i=z*width+x;double bx=(x+.5-width/2.0)*bpp,bz=(z+.5-height/2.0)*bpp;
            long a=System.nanoTime();int[] c=terrain.sampleColumn(bx,bz);long b=System.nanoTime();
            var p=sections.profile(bx,bz,c[0],c[1],Math.max(8,bpp));int m=p.surfaceMaterial();long d=System.nanoTime();
            var cl=climate.climateAt(bx,bz,p.topNonAirY());long e=System.nanoTime();
            heights[i]=c[0];water[i]=c[1];materials[i]=m;temps[i]=(float)cl.temperature();humidity[i]=(float)cl.humidity();wx[i]=(float)cl.wind().x();wz[i]=(float)cl.wind().z();
            hc.add(b-a);pc.add(d-b);cc.add(e-d);count.increment();
        });
        job.start(progressive);long first=0,overview=0;int coarse=0;int initialStep=progressive?8:1;
        BufferedImage coarseImage=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        while(!job.complete()) {
            if(job.failure()!=null)throw new RuntimeException(job.failure());
            var row=job.poll();if(row==null){Thread.sleep(1);continue;}
            if(first==0)first=System.nanoTime()-start;
            if(row.step()==initialStep) {
                for(int z=row.z();z<Math.min(height,row.z()+row.step());z++)for(int x=0;x<width;x++)
                    coarseImage.setRGB(x,z,colour(heights[row.z()*width+x-x%row.step()],materials[row.z()*width+x-x%row.step()]));
                if(++coarse==(height+initialStep-1)/initialStep) {
                    overview=System.nanoTime()-start;ImageIO.write(coarseImage,"png",out.resolve("overview.png").toFile());
                }
            }
        }
        long total=System.nanoTime()-start;workers.shutdown();workers.awaitTermination(10,TimeUnit.SECONDS);
        if(count.sum()!=heights.length)throw new AssertionError("resampled or missing pixels: "+count.sum());
        long hash=1;var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        for(int i=0;i<heights.length;i++) {
            hash=31*hash+heights[i];hash=31*hash+water[i];hash=31*hash+materials[i];
            hash=31*hash+Float.floatToIntBits(temps[i]);hash=31*hash+Float.floatToIntBits(humidity[i]);
            hash=31*hash+Float.floatToIntBits(wx[i]);hash=31*hash+Float.floatToIntBits(wz[i]);
            image.setRGB(i%width,i/width,colour(heights[i],materials[i]));
        }
        ImageIO.write(image,"png",out.resolve("final.png").toFile());
        String json=String.format(java.util.Locale.ROOT,"{\"progressive\":%s,\"width\":%d,\"height\":%d,\"samples\":%d,\"firstRowSeconds\":%.3f,\"overviewSeconds\":%.3f,\"totalSeconds\":%.3f,\"heightCpuSeconds\":%.3f,\"profileCpuSeconds\":%.3f,\"climateCpuSeconds\":%.3f,\"checksum\":\"%d\"}%n",progressive,width,height,count.sum(),first/1e9,overview/1e9,total/1e9,hc.sum()/1e9,pc.sum()/1e9,cc.sum()/1e9,hash);
        Files.writeString(out.resolve("metrics.json"),json);System.out.print(json);
    }
    private static int colour(int height,int material) {
        int kind=TerrainSections.Material.kind(material).ordinal();
        int[] colors={0,0x3f76e4,0x9a9187,0xa8997c,0x677c46,0xd2c090,0xe7f0f5,0xb6dce5,0x99c9da,0xd2e0e5,0x847970,0x847970};
        int base=colors[kind];double b=Math.clamp(.8+(height-63)/2000.0,.5,1.2);
        return Math.min(255,(int)((base>>16&255)*b))<<16|Math.min(255,(int)((base>>8&255)*b))<<8|Math.min(255,(int)((base&255)*b));
    }
}
