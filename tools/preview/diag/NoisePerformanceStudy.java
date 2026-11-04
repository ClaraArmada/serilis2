import net.github.claraworlddom.serilis.common.world.tectonic.TerrainNoise;
import java.util.*;
import java.nio.file.*;

/** Frozen eight-independent-hash baseline versus the current implementation; every sampled result must be bit-identical. */
public class NoisePerformanceStudy {
    static final double[][] G={{1,1,0},{-1,1,0},{1,-1,0},{-1,-1,0},{1,0,1},{-1,0,1},{1,0,-1},{-1,0,-1},{0,1,1},{0,-1,1},{0,1,-1},{0,-1,-1}};
    static double grad(TerrainNoise t,int x,int y,int z,int salt,double dx,double dy,double dz){
        double[] g=G[(int)Long.remainderUnsigned(t.hash(x,y,z,salt),12)];return g[0]*dx+g[1]*dy+g[2]*dz;
    }
    static double lerp(double t,double a,double b){return a+t*(b-a);}
    static double fade(double t){return t*t*t*(t*(t*6-15)+10);}
    static double legacy(TerrainNoise t,double x,double y,double z,int salt){
        int ix=(int)Math.floor(x),iy=(int)Math.floor(y),iz=(int)Math.floor(z);
        double fx=x-ix,fy=y-iy,fz=z-iz,u=fade(fx),v=fade(fy),w=fade(fz);
        double a=lerp(u,grad(t,ix,iy,iz,salt,fx,fy,fz),grad(t,ix+1,iy,iz,salt,fx-1,fy,fz));
        double b=lerp(u,grad(t,ix,iy+1,iz,salt,fx,fy-1,fz),grad(t,ix+1,iy+1,iz,salt,fx-1,fy-1,fz));
        double c=lerp(u,grad(t,ix,iy,iz+1,salt,fx,fy,fz-1),grad(t,ix+1,iy,iz+1,salt,fx-1,fy,fz-1));
        double d=lerp(u,grad(t,ix,iy+1,iz+1,salt,fx,fy-1,fz-1),grad(t,ix+1,iy+1,iz+1,salt,fx-1,fy-1,fz-1));
        return lerp(w,lerp(v,a,b),lerp(v,c,d));
    }
    static long checksum(TerrainNoise noise){
        Random r=new Random(41);long sum=0;
        for(int i=0;i<10000;i++) {double x=(r.nextDouble()-.5)*40_000_000,y=(r.nextDouble()-.5)*100,z=(r.nextDouble()-.5)*40_000_000;
            sum=(sum^Double.doubleToLongBits(noise.noise(x,y,z,r.nextInt())))*0x100000001B3L;}
        return sum;
    }
    static double sink;
    static double bench(boolean old,TerrainNoise t,double[][] p){long start=System.nanoTime();double sum=0;
        for(int rep=0;rep<50;rep++)for(int i=0;i<p.length;i++)sum+=old?legacy(t,p[i][0],p[i][1],p[i][2],i):t.noise(p[i][0],p[i][1],p[i][2],i);
        sink+=sum;return(System.nanoTime()-start)/1e6;}
    public static void main(String[] args)throws Exception{
        var noise=new TerrainNoise(777);long hash=checksum(noise);System.out.println("compatibility checksum="+hash);
        double[][] p=new double[4096][3];Random r=new Random(7);for(var point:p)for(int i=0;i<3;i++)point[i]=(r.nextDouble()-.5)*1e6;
        for(int i=0;i<p.length;i++)if(Double.doubleToLongBits(legacy(noise,p[i][0],p[i][1],p[i][2],i))!=Double.doubleToLongBits(noise.noise(p[i][0],p[i][1],p[i][2],i)))throw new AssertionError("noise changed");
        for(int i=0;i<4;i++){bench(true,noise,p);bench(false,noise,p);}
        double[] old=new double[9],now=new double[9];for(int i=0;i<9;i++){if(i%2==0){old[i]=bench(true,noise,p);now[i]=bench(false,noise,p);}else{now[i]=bench(false,noise,p);old[i]=bench(true,noise,p);}}
        Arrays.sort(old);Arrays.sort(now);String json=String.format(Locale.ROOT,"{\"samplesPerTrial\":204800,\"trials\":9,\"legacyMedianMs\":%.4f,\"currentMedianMs\":%.4f,\"checksum\":\"%d\",\"paritySamples\":4096}",old[4],now[4],hash);
        Path out=Path.of(args[0]);Files.createDirectories(out.getParent());Files.writeString(out,json);System.out.println(json);
    }
}
