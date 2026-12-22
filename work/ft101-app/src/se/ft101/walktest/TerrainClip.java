package se.ft101.walktest;

/** Pixel bounds of a saved rectangle in a Web Mercator terrain tile. */
public final class TerrainClip {
 private TerrainClip(){}
 public static int[] pixels(double south,double west,double north,double east,int z,int x,int y){
  double scale=Math.scalb(256.0,z);
  return new int[]{edge((west+180)/360*scale-x*256.0),edge(mercator(north)*scale-y*256.0),edge((east+180)/360*scale-x*256.0),edge(mercator(south)*scale-y*256.0)};
 }
 private static int edge(double value){return (int)Math.max(0,Math.min(256,Math.ceil(value)));}
 private static double mercator(double latitude){double angle=Math.toRadians(latitude);return (1-Math.log(Math.tan(angle)+1/Math.cos(angle))/Math.PI)/2;}
}
