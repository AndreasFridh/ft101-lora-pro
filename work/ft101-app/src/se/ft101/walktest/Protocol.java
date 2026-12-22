package se.ft101.walktest;
import org.json.JSONObject;
import java.util.regex.*;
import java.util.Locale;

public final class Protocol {
 private static final Pattern RESULT=Pattern.compile("(?:\\+?PINGPONG\\s*[:=]\\s*)?(\\d+)\\s*,\\s*\\{([^}]+)\\}\\s*,\\s*\\{([^}]+)\\}");
 public static final class Stats {
  public int state; public long upSent,upOk,downSent,downOk; public double masterRssi,masterSnr,slaveRssi,slaveSnr,masterLon,masterLat,slaveLon,slaveLat;
  public JSONObject json() throws Exception {JSONObject j=new JSONObject();j.put("state",state);j.put("upSent",upSent);j.put("upOk",upOk);j.put("downSent",downSent);j.put("downOk",downOk);j.put("masterRssi",masterRssi);j.put("masterSnr",masterSnr);j.put("slaveRssi",slaveRssi);j.put("slaveSnr",slaveSnr);return j;}
 }
 public static Stats parse(String line) {
  Matcher m=RESULT.matcher(line.trim());if(!m.matches())return null;
  try {String[] a=m.group(2).split(","),b=m.group(3).split(",");if(a.length!=6||b.length!=6)return null;
   Stats s=new Stats();s.state=Integer.parseInt(m.group(1));s.upSent=Long.parseLong(a[0].trim());s.upOk=Long.parseLong(a[1].trim());s.masterRssi=Double.parseDouble(a[2].trim());s.masterSnr=Double.parseDouble(a[3].trim());s.masterLon=Double.parseDouble(a[4].trim())/1e6;s.masterLat=Double.parseDouble(a[5].trim())/1e6;
   s.downSent=Long.parseLong(b[0].trim());s.downOk=Long.parseLong(b[1].trim());s.slaveRssi=Double.parseDouble(b[2].trim());s.slaveSnr=Double.parseDouble(b[3].trim());s.slaveLon=Double.parseDouble(b[4].trim())/1e6;s.slaveLat=Double.parseDouble(b[5].trim())/1e6;
   if(s.upSent<0||s.upOk<0||s.downSent<0||s.downOk<0)return null;return s;
  }catch(Exception e){return null;}
 }
 public static String start(String kit,int role,int sf,int power,long frequency,double lon,double lat,int interval) {
  if(kit==null||!kit.matches("[a-zA-Z0-9]{6}"))throw new IllegalArgumentException("Kit ID must contain exactly 6 letters or digits.");
  if(role<0||role>1)throw new IllegalArgumentException("Select Master or Slave.");
  if(sf<7||sf>12)throw new IllegalArgumentException("Spreading factor must be SF7–SF12.");
  if(power<0||power>7)throw new IllegalArgumentException("Transmit power must be one of the supported values: 2–16 dBm.");
  if(frequency<863000000L||frequency>870000000L)throw new IllegalArgumentException("Frequency must be 863–870 MHz.");
  if(interval<1||interval>3600)throw new IllegalArgumentException("Packet interval must be a whole number from 1 to 3600 seconds.");
  if(!Double.isFinite(lon)||!Double.isFinite(lat)||Math.abs(lon)>180||Math.abs(lat)>90)throw new IllegalArgumentException("GPS coordinates are outside the valid latitude/longitude range.");
  return String.format(Locale.US,"AT+PINGPONG=1,%s,%d,%d,%d,%d,%.6f,%.6f,%d",kit,role,12-sf,power,frequency,lon*1e6,lat*1e6,interval);
 }
 public static int pollMillis(int seconds){return Math.max(250,Math.min(3000,seconds*250));}
 public static int allowanceMillis(int seconds){return seconds>=10?3000:pollMillis(seconds);}
}
