package se.ft101.walktest;

import java.util.Locale;
import java.util.regex.*;

/** AP transport v1. Command acceptance alone is never an RF acknowledgement. */
public final class RawRadio {
 public static final class Reception {
  public final byte[] packet;
  public final LocationExchange.Signal signal;
  private Reception(byte[] packet,LocationExchange.Signal signal){this.packet=packet;this.signal=signal;}
 }
 private static final Pattern RX=Pattern.compile("^\\+AP:RX,44,(-?[0-9]{1,3}),(-?[0-9]{1,2}),([0-9A-Fa-f]{88})$");
 public static boolean capable(String line){return "+AP:CAP,1,44".equals(line);}
 public static String start(int sf,int power,long frequency){
  if(sf<7||sf>12||power<0||power>7||frequency<863000000||frequency>870000000)throw new IllegalArgumentException("Radio settings");
  return "AP+START="+(12-sf)+","+power+","+frequency;
 }
 public static String send(byte[] packet){
  if(SfPacket.isFrame(packet))SfPacket.decode(packet);else LocationPacket.decode(packet);
  StringBuilder b=new StringBuilder("AP+SEND=");
  for(byte v:packet)b.append(String.format(Locale.US,"%02X",v&255));
  return b.toString();
 }
 public static Reception receive(String line){
  if(line==null)return null;Matcher m=RX.matcher(line);if(!m.matches())return null;
  try{
   byte[] bytes=new byte[44];for(int i=0;i<44;i++)bytes[i]=(byte)Integer.parseInt(m.group(3).substring(i*2,i*2+2),16);
   if(SfPacket.isFrame(bytes))SfPacket.decode(bytes);else LocationPacket.decode(bytes);
   return new Reception(bytes,new LocationExchange.Signal(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2))));
  }catch(IllegalArgumentException e){return null;}
 }
}
