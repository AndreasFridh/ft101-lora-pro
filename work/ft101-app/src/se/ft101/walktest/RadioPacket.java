package se.ft101.walktest;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

/** Validated packet evidence emitted by the FT101 0103 PingPong receive callback. */
public final class RadioPacket {
 private static final Pattern RECEIVE=Pattern.compile("\\[(Master|Slave)\\] Recv (Ping|Pong) Msg \\[([0-9]+)\\]: \\{([0-9A-Fa-f ]+)\\}, Rssi = (-?[0-9]+), Snr = (-?[0-9]+)");
 public final boolean ping;
 public final String kit;
 public final int sent,received,flags;
 public final double latitude,longitude,rssi,snr,peerRssi,peerSnr;
 private RadioPacket(boolean ping,String kit,int sent,int received,int flags,double latitude,double longitude,double rssi,double snr,double peerRssi,double peerSnr){this.ping=ping;this.kit=kit;this.sent=sent;this.received=received;this.flags=flags;this.latitude=latitude;this.longitude=longitude;this.rssi=rssi;this.snr=snr;this.peerRssi=peerRssi;this.peerSnr=peerSnr;}
 public static RadioPacket parse(String line){
  Matcher m=RECEIVE.matcher(line.trim());if(!m.matches())return null;
  try{
   boolean ping=m.group(2).equals("Ping");if(ping!=m.group(1).equals("Slave"))return null;
   String hex=m.group(4).replace(" ","");if(hex.length()!=44)return null;
   byte[] bytes=new byte[22];for(int i=0;i<bytes.length;i++)bytes[i]=(byte)Integer.parseInt(hex.substring(i*2,i*2+2),16);
   if(crc8(bytes,21)!=(bytes[21]&255))return null;
   String kit=new String(bytes,0,6,StandardCharsets.US_ASCII);if(!kit.matches("[a-zA-Z0-9]{6}"))return null;
   ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);int sent=b.getShort(6)&65535,received=b.getShort(8)&65535,flags=bytes[20]&255;
   if((flags&~3)!=0||ping!=((flags&1)!=0))return null;
   double lon=b.getInt(12)/1e6,lat=b.getInt(16)/1e6,rssi=-Math.abs(Integer.parseInt(m.group(5))),snr=Integer.parseInt(m.group(6));
   if(Math.abs(lat)>90||Math.abs(lon)>180||rssi< -150||snr< -40||snr>40)return null;
   return new RadioPacket(ping,kit,sent,received,flags,lat,lon,rssi,snr,-(bytes[10]&255),bytes[11]);
  }catch(RuntimeException e){return null;}
 }
 public static int crc8(byte[] bytes,int length){int crc=0;for(int i=0;i<length;i++){crc^=bytes[i]&255;for(int bit=0;bit<8;bit++)crc=((crc<<1)^((crc&128)!=0?7:0))&255;}return crc;}
}
