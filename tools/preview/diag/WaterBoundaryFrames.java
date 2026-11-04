import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Exact material section with explicit coordinates and vertical limits for matched boundary comparisons.
 * Args: seed x z dx dz bottom top output.png. 128 columns, anchor at pixel 64. */
public class WaterBoundaryFrames {
    public static void main(String[] a)throws Exception {
        var t=new TectonicTerrain(Long.parseLong(a[0]),63,new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,32768,2),4);
        var s=new TerrainSections(t,new ClimateModel(t,63),63);
        int x=Integer.parseInt(a[1]),z=Integer.parseInt(a[2]),dx=Integer.parseInt(a[3]),dz=Integer.parseInt(a[4]);
        int bottom=Integer.parseInt(a[5]),top=Integer.parseInt(a[6]);Path out=Path.of(a[7]);Files.createDirectories(out.getParent());
        var im=new BufferedImage(128,top-bottom+1,BufferedImage.TYPE_INT_RGB);
        for(int k=0;k<128;k++){
            ColumnProfile p=s.column(t.shape().canonicalX(x+(k-64)*dx),z+(k-64)*dz);
            for(int y=bottom;y<=top;y++)im.setRGB(k,top-y,switch(Material.kind(p.material(y))){
                case AIR->0xd0e5ef;case WATER->0x2476b9;case SNOW,ICE,FIRN,PACKED_ICE->0xebf0f2;default->0x847f70;});
        }
        ImageIO.write(im,"png",out.toFile());
    }
}
