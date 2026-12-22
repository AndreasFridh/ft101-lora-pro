package se.ft101.walktest;
import java.util.Arrays;
public final class TerrainClipTest {
 private static void check(int[] actual,int... expected){if(!Arrays.equals(actual,expected))throw new AssertionError(Arrays.toString(actual)+" != "+Arrays.toString(expected));}
 private static double lon(double pixel){return pixel/(256*8192)*360-180;}
 private static double lat(double pixel){return Math.toDegrees(Math.atan(Math.sinh(Math.PI*(1-2*pixel/(256*8192)))));}
 public static void main(String[] args){
  int x=4096,y=4096;double origin=x*256.0;
  check(TerrainClip.pixels(-1,-1,1,1,13,x,y),0,0,256,256);
  check(TerrainClip.pixels(-1,1,1,2,13,x,y),256,0,256,256);
  check(TerrainClip.pixels(lat(origin+199.5),lon(origin+11.5),lat(origin+21.5),lon(origin+220.5),13,x,y),12,22,221,200);
  check(TerrainClip.pixels(lat(origin+700),lon(origin-100),lat(origin-100),lon(origin+40.5),13,x,y),0,0,41,256);
  check(TerrainClip.pixels(1,-2,2,-1,13,x,y),0,0,0,0);
  System.out.println("Terrain clipping checks passed: full/intersecting/outside tiles and exact rectangle edges");
 }
}
