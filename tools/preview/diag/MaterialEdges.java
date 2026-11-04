import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import java.util.*;
public class MaterialEdges {
    public static void main(String[] args) {
        TectonicTerrain t=new TectonicTerrain(6349830439679693665L,63,new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,32768,2),4,1);
        TerrainSections ts=new TerrainSections(t,new ClimateModel(t,63),63);
        int n=256,x0=9792,z0=-1120;
        ColumnProfile[] p=new ColumnProfile[n*n];
        for(int sx=0;sx<n/16;sx++)for(int sz=0;sz<n/16;sz++){
            var f=ts.footprint(x0/16+sx,z0/16+sz);
            for(int x=0;x<16;x++)for(int z=0;z<16;z++)p[(sx*16+x)*n+sz*16+z]=f.column(x,z);
        }
        for(int x=1;x<n;x++) {
            int run=0,start=0;
            for(int z=0;z<n;z++) {
                var a=p[(x-1)*n+z];var b=p[x*n+z];
                boolean edge=!a.hasWater()&&!b.hasWater()&&a.surfaceMaterial()!=b.surfaceMaterial();
                if(edge){if(run++==0)start=z;}
                if((!edge||z==n-1)&&run>0){
                    if(run>=24) {
                        var aa=p[(x-1)*n+start];var bb=p[x*n+start];
                        System.out.printf("x=%d z=%d..%d len=%d materials=%d/%d rocks=%s/%s%n",x0+x,z0+start,z0+z,run,aa.surfaceMaterial(),bb.surfaceMaterial(),RockType.byIndex(aa.rockAt(aa.height())),RockType.byIndex(bb.rockAt(bb.height())));
                    }
                    run=0;
                }
            }
        }
        for(int z=1;z<n;z++) {
            int run=0,start=0;
            for(int x=0;x<n;x++) {
                var a=p[x*n+z-1];var b=p[x*n+z];
                boolean edge=!a.hasWater()&&!b.hasWater()&&a.surfaceMaterial()!=b.surfaceMaterial();
                if(edge){if(run++==0)start=x;}
                if((!edge||x==n-1)&&run>0){
                    if(run>=24)System.out.printf("z=%d x=%d..%d len=%d%n",z0+z,x0+start,x0+x,run);
                    run=0;
                }
            }
        }
        for(int z=-1088;z<=-960;z+=8)for(int x : new int[]{9903,9904,9919,9920,9935,9936}) {
            var c=ts.column(x,z);System.out.printf("point %d,%d h=%d m=%d rock=%s%n",x,z,c.height(),c.surfaceMaterial(),RockType.byIndex(c.rockAt(c.height())));
        }
    }
}
