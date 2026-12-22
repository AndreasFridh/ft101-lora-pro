package se.ft101.walktest;
public class ProtocolTest {
 static void check(boolean c,String m){if(!c)throw new AssertionError(m);}
 public static void main(String[] a){
  Protocol.Stats s=Protocol.parse("+PINGPONG:3,{14,14,-16,12,-45625000,12875000},{14,14,-17,13,-45645000,12880000}");check(s!=null&&s.state==3&&s.upSent==14&&s.downOk==14,"synthetic reply");check(Math.abs(s.slaveLat-12.88)<1e-8,"microdegrees");
  check(Protocol.parse("3,{1,2},{3,4}")==null,"reject partial tuples");check(Protocol.parse("ERROR")==null,"ignore error");check(Protocol.parse("3,{-1,0,0,0,0,0},{0,0,0,0,0,0}")==null,"reject negative count");
  check(Protocol.parse("[debug] TX: +PINGPONG:3,{14,14,-16,12,0,0},{14,14,-17,13,0,0}")==null,"ignore embedded debug echo to avoid duplicate observations");
  String c=Protocol.start("123456",0,7,0,867100000,-45.641,12.877,10);check(c.equals("AT+PINGPONG=1,123456,0,5,0,867100000,-45641000.000000,12877000.000000,10"),"exact EU868 encoding");check(Protocol.start("123456",1,12,7,868100000,0,0,10).contains(",1,0,7,868100000,"),"SF12 and power index");
  for(String kit:new String[]{null,"12345","123456\r\nAT"}){try{Protocol.start(kit,0,7,0,867100000,0,0,10);throw new AssertionError("unsafe kit accepted");}catch(IllegalArgumentException expected){}}
  try{Protocol.start("123456",0,7,0,867100000,Double.NaN,0,10);throw new AssertionError("NaN accepted");}catch(IllegalArgumentException expected){}
  for(int seconds:new int[]{1,5,3600})check(Protocol.start("123456",1,7,0,867100000,0,0,seconds).endsWith(","+seconds),"short interval exact command");
  for(int seconds:new int[]{0,3601})try{Protocol.start("123456",1,7,0,867100000,0,0,seconds);throw new AssertionError("Invalid interval accepted");}catch(IllegalArgumentException expected){check(expected.getMessage().contains("1 to 3600"),"explicit interval warning");}
  check(Protocol.pollMillis(1)==250&&Protocol.pollMillis(5)==1250,"faster polling for shorter tests");
  System.out.println("Protocol tests passed: synthetic reply, coordinate scaling, exact command, EU868 settings, malformed replies and validation");
 }
}
