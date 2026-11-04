import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

/** Bounded exact chunk-neighbour checks; includes propagation after containment and wet/wet level cliffs.
 * Args seed outputDirectory. Counts water/air faces in actual profiles, not just heights or frozen top colours. */
public class WaterBoundaryStudy {
    static final int[][] DIRECTIONS={{1,0},{-1,0},{0,1},{0,-1}};
    static final int[][] SITES={{2944,-5824},{9856,-912},{-13424,-784},{-15118,5681},{6814,790},{1216,-7145},{-16384,4608},{2453,1337}};
    static long key(int x,int z){return (long)x<<32 | (z&0xffffffffL);}
    static Object field(Object object,String name)throws Exception {var f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(object);}
    public static void main(String[] args)throws Exception {
        long seed=Long.parseLong(args[0]);Path out=Path.of(args[1]);Files.createDirectories(out);
        var terrain=new TectonicTerrain(seed,63,new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,32768,2),4);
        var sections=new TerrainSections(terrain,new ClimateModel(terrain,63),63);
        var sites=new ArrayList<int[]>(Arrays.asList(SITES));
        float[][] reaches=terrain.hydrology().segments();
        for(int k=0;k<8&&reaches.length>0;k++){
            float[] s=reaches[Math.min(reaches.length-1,(int)((k+0.5)*reaches.length/8))];
            sites.add(new int[]{terrain.shape().canonicalX((int)((s[0]+s[2])/2)),(int)((s[1]+s[3])/2)});
        }
        double[] lakes=(double[])field(terrain.hydrology(),"lakeLevel");
        float[] lakeX=(float[])field(terrain.hydrology(),"pointX"),lakeZ=(float[])field(terrain.hydrology(),"pointZ");
        int lakeSites=0;
        for(int k=0;k<lakes.length&&lakeSites<2;k++)if(!Double.isNaN(lakes[k])){
            int x=(int)lakeX[k],z=(int)lakeZ[k];int[] c=terrain.columnAt(x,z);
            if(c[1]>c[0]&&terrain.hydrology().waterBody(x,z,true,c[0])==Hydrology.WaterBody.LAKE){sites.add(new int[]{x,z});lakeSites++;}
        }
        int wet=0,dryEdges=0,wetDrops=0,faces=0,dryFaces=0,largeFaces=0,unexplained=0,maxFace=0,worstX=0,worstZ=0,worstDx=1,worstDz=0;
        int seaSamples=0,lakeSamples=0,riverSamples=0;
        StringBuilder patches=new StringBuilder();
        for(int[] site:sites){
            int n=80,x0=Math.floorDiv(site[0],16)*16-32,z0=Math.floorDiv(site[1],16)*16-32;
            int[] h=new int[n*n],w=new int[n*n];
            for(int sx=0;sx<5;sx++)for(int sz=0;sz<5;sz++){
                var columns=terrain.chunkColumns(x0+sx*16,z0+sz*16);
                for(int x=0;x<16;x++)for(int z=0;z<16;z++){
                    int i=(sz*16+z)*n+sx*16+x,j=x*16+z;h[i]=columns.heights()[j];w[i]=columns.waterLevels()[j];
                }
            }
            int patchFaces=0,patchDry=0;var profiles=new HashMap<Long,ColumnProfile>();
            for(int z=1;z<n-1;z++)for(int x=1;x<n-1;x++){
                int i=z*n+x;if(w[i]<=h[i])continue;wet++;
                if(i%32==0)switch(terrain.hydrology().waterBody(terrain.shape().canonicalX(x0+x),z0+z,true,h[i])){
                    case SEA -> seaSamples++;case LAKE -> lakeSamples++;case RIVER -> riverSamples++;default -> {}
                }
                for(int[] d:DIRECTIONS){
                    int j=(z+d[1])*n+x+d[0],support=Math.max(h[j],w[j]);
                    if(w[i]<=support)continue;
                    boolean dry=w[j]<=h[j];if(dry){dryEdges++;patchDry++;}else if(w[i]-support>1)wetDrops++;
                    int px=terrain.shape().canonicalX(x0+x),pz=z0+z,nx=terrain.shape().canonicalX(px+d[0]),nz=pz+d[1];
                    ColumnProfile a=profiles.computeIfAbsent(key(px,pz),unused->sections.column(px,pz));
                    ColumnProfile b=profiles.computeIfAbsent(key(nx,nz),unused->sections.column(nx,nz));
                    int exposed=0;
                    for(int y=Math.max(a.height()+1,support+1);y<=w[i];y++)
                        if(Material.kind(a.material(y))==Material.WATER&&Material.kind(b.material(y))==Material.AIR)exposed++;
                    if(exposed>0){
                        faces++;patchFaces++;if(exposed>1)largeFaces++;
                        if(!dry&&w[i]-w[j]>Math.max(0,h[i]-h[j])+1)unexplained++;
                        if(dry){dryFaces++;System.out.println("dry-face "+px+","+pz+" -> "+nx+","+nz+" columns="+Arrays.toString(terrain.columnAt(px,pz))+" / "+Arrays.toString(terrain.columnAt(nx,nz)));}
                        if(exposed>maxFace){maxFace=exposed;worstX=px;worstZ=pz;worstDx=d[0];worstDz=d[1];}
                    }
                }
            }
            if(patches.length()>0)patches.append(',');
            patches.append(String.format(Locale.ROOT,"{\"x\":%d,\"z\":%d,\"dryBoundaryCandidates\":%d,\"actualWaterAirFaces\":%d}",site[0],site[1],patchDry,patchFaces));
        }
        String result=String.format(Locale.ROOT,"{\"seed\":\"%d\",\"patches\":[%s],\"checkedColumns\":%d,\"wetColumns\":%d,\"dryBoundaryCandidates\":%d,\"wetLevelDropsOverOne\":%d,\"actualWaterAirFaces\":%d,\"maxExposedFaceBlocks\":%d,\"worstX\":%d,\"worstZ\":%d,\"directionX\":%d,\"directionZ\":%d}",seed,patches,sites.size()*78*78,wet,dryEdges,wetDrops,faces,maxFace,worstX,worstZ,worstDx,worstDz);
        result=result.substring(0,result.length()-1)+",\"actualDryFaces\":"+dryFaces+",\"actualFacesOverOne\":"+largeFaces+",\"headDropsBeyondBedDescentPlusOne\":"+unexplained+",\"classifiedSeaSamples\":"+seaSamples+",\"classifiedLakeSamples\":"+lakeSamples+",\"classifiedRiverSamples\":"+riverSamples+"}";
        Files.writeString(out.resolve("metrics.json"),result);System.out.println(result);
        if(maxFace>0){
            var coastMethod=TectonicTerrain.class.getDeclaredMethod("coasts");coastMethod.setAccessible(true);Object coast=coastMethod.invoke(terrain);
            var sample=coast.getClass().getDeclaredMethod("sample",double.class,double.class);sample.setAccessible(true);
            var pond=Hydrology.class.getDeclaredMethod("smallLakeLevel",double.class,double.class);pond.setAccessible(true);
            for(int k=-3;k<=3;k++){
                int x=worstX+k*worstDx,z=worstZ+k*worstDz;
                int[] c=terrain.columnAt(x,z);
                System.out.println("boundary "+x+","+z+" exact="+Arrays.toString(c)+" lod="+Arrays.toString(terrain.lodColumnAt(x,z))+" body="+terrain.hydrology().waterBody(x,z,c[1]>c[0],c[0])+" pond="+pond.invoke(terrain.hydrology(),(double)x,(double)z)+" "+sample.invoke(coast,(double)x,(double)z));
            }
            int top=Math.max(sections.column(worstX,worstZ).topNonAirY(),sections.column(worstX+worstDx,worstZ+worstDz).topNonAirY())+12;
            int bottom=Math.min(sections.column(worstX,worstZ).height(),sections.column(worstX+worstDx,worstZ+worstDz).height())-24;
            BufferedImage image=new BufferedImage(128,top-bottom+1,BufferedImage.TYPE_INT_RGB);
            for(int k=0;k<128;k++){
                ColumnProfile p=sections.column(terrain.shape().canonicalX(worstX+(k-64)*worstDx),worstZ+(k-64)*worstDz);
                for(int y=bottom;y<=top;y++)image.setRGB(k,top-y,switch(Material.kind(p.material(y))){case AIR->0xd0e5ef;case WATER->0x2476b9;case SNOW,ICE,FIRN,PACKED_ICE->0xebf0f2;default->0x847f70;});
            }
            ImageIO.write(image,"png",out.resolve("worst-section.png").toFile());
        }
    }
}
