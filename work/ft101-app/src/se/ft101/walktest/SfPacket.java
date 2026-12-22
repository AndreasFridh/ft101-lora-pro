package se.ft101.walktest;
import java.nio.*;import java.util.zip.CRC32;

/** AP v2 SF-test protocol, retaining the installed radio's AP/44-byte envelope. */
public final class SfPacket {
 public static final int PING=1,PONG=2,SWEEP=1,ADAPTIVE=2;
 public int type,mode,sf,nextSf,step,accuracy=255;
 public long kit,session,sequence,ack,epoch;
 public boolean gpsValid,signalValid;public double lat,lon,rssi,snr;
 public byte[] encode(){validate();ByteBuffer b=ByteBuffer.allocate(44).order(ByteOrder.BIG_ENDIAN);
  b.put((byte)'A').put((byte)'P').put((byte)2).put((byte)type);
  b.put((byte)((gpsValid?1:0)|(signalValid?2:0)|(mode==ADAPTIVE?4:0)|((nextSf-7)<<3))).put((byte)sf).put((byte)step).put((byte)accuracy);
  b.putInt((int)kit).putInt((int)session).putInt((int)sequence).putInt((int)epoch);
  b.putInt(gpsValid?(int)Math.round(lat*1e6):0).putInt(gpsValid?(int)Math.round(lon*1e6):0).putInt((int)ack);
  b.putShort((short)(signalValid?Math.round(rssi*10):0)).putShort((short)(signalValid?Math.round(snr*4):0));
  CRC32 crc=new CRC32();crc.update(b.array(),0,40);b.putInt((int)crc.getValue());return b.array();
 }
 public static boolean isFrame(byte[] bytes){return bytes!=null&&bytes.length==44&&bytes[0]=='A'&&bytes[1]=='P'&&bytes[2]==2;}
 public static SfPacket decode(byte[] bytes){if(!isFrame(bytes))throw new IllegalArgumentException("SF packet length/magic");
  CRC32 crc=new CRC32();crc.update(bytes,0,40);ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);b.get();b.get();if(b.get()!=2)throw new IllegalArgumentException("SF packet version");
  SfPacket p=new SfPacket();p.type=b.get()&255;int flags=b.get()&255;if((flags&192)!=0)throw new IllegalArgumentException("SF packet flags");
  p.gpsValid=(flags&1)!=0;p.signalValid=(flags&2)!=0;p.mode=(flags&4)!=0?ADAPTIVE:SWEEP;p.nextSf=7+((flags>>3)&7);
  p.sf=b.get()&255;p.step=b.get()&255;p.accuracy=b.get()&255;p.kit=Integer.toUnsignedLong(b.getInt());p.session=Integer.toUnsignedLong(b.getInt());p.sequence=Integer.toUnsignedLong(b.getInt());p.epoch=Integer.toUnsignedLong(b.getInt());
  p.lat=b.getInt()/1e6;p.lon=b.getInt()/1e6;p.ack=Integer.toUnsignedLong(b.getInt());p.rssi=b.getShort()/10.0;p.snr=b.getShort()/4.0;
  if(Integer.toUnsignedLong(b.getInt())!=crc.getValue())throw new IllegalArgumentException("SF packet CRC");p.validate();return p;
 }
 private void validate(){if(type!=PING&&type!=PONG||mode!=SWEEP&&mode!=ADAPTIVE||sf<7||sf>12||nextSf<7||nextSf>12||step<10||step>120||accuracy<0||accuracy>255)throw new IllegalArgumentException("SF packet settings");
  for(long n:new long[]{kit,session,sequence,ack,epoch})if(n<0||n>0xffffffffL)throw new IllegalArgumentException("SF packet range");
  if(session==0||epoch==0||gpsValid&&(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)||signalValid&&(!Double.isFinite(rssi)||!Double.isFinite(snr)||rssi< -150||rssi>0||snr< -40||snr>40))throw new IllegalArgumentException("SF packet data");
 }
}
