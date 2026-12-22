package se.ft101.walktest;

import java.util.*;

/** Transport-independent Andreas protocol. Times are supplied by a monotonic clock. */
public final class LocationExchange {
 public static final class Fix {
  public final double latitude,longitude,accuracy;
  public final long utcSeconds;
  public final boolean valid;
  public Fix(double latitude,double longitude,double accuracy,long utcSeconds,boolean valid){
   if(utcSeconds<0||utcSeconds>0xffffffffL)throw new IllegalArgumentException("UTC range");
   if(valid&&(!Double.isFinite(latitude)||!Double.isFinite(longitude)||Math.abs(latitude)>90||Math.abs(longitude)>180||!Double.isFinite(accuracy)||accuracy<0))throw new IllegalArgumentException("GPS fix");
   this.latitude=latitude;this.longitude=longitude;this.accuracy=accuracy;this.utcSeconds=utcSeconds;this.valid=valid;
  }
  public static Fix unknown(long utcSeconds){return new Fix(0,0,0,utcSeconds,false);}
 }
 public static final class Signal {
  public final double rssi,snr;
  public Signal(double rssi,double snr){if(!Double.isFinite(rssi)||!Double.isFinite(snr)||rssi< -150||rssi>0||snr< -40||snr>40)throw new IllegalArgumentException("Signal range");this.rssi=rssi;this.snr=snr;}
 }
 public static final class Measurement {
  public final long session,sequence,startedAt,deadline;
  public final int role;
  public final Fix own;
  public Fix peer;
  public Signal rxSignal,txSignal;
  public boolean received,confirmed,complete;
  public long receivedAt=-1,confirmedAt=-1;
  private Measurement(long session,long sequence,long startedAt,long deadline,int role,Fix own){this.session=session;this.sequence=sequence;this.startedAt=startedAt;this.deadline=deadline;this.role=role;this.own=own;}
 }
 public static final class Reception {
  public final Measurement measurement;
  public final byte[] response;
  private Reception(Measurement m,byte[] response){this.measurement=m;this.response=response;}
 }
 public static final class Transmission {
  public final Measurement measurement;
  public final byte[] bytes;
  private Transmission(Measurement m,byte[] bytes){this.measurement=m;this.bytes=bytes;}
 }
 private final boolean master;
 private final long kit,interval,replyTimeout;
 private long session,nextSequence=1,lastPingSequence,lastPongSequence;
 private Signal lastPongSignal;
 private final LinkedHashMap<Long,Measurement> pending=new LinkedHashMap<>();
 private final Set<Long> retiredSessions=new HashSet<>();
 private long lastNow=-1;
 public LocationExchange(String kit,boolean master,long masterSession,int intervalSeconds,int replyTimeoutMillis){
  this.kit=LocationPacket.kitHash(kit);this.master=master;
  if(masterSession<0||masterSession>0xffffffffL||master&&masterSession==0||intervalSeconds<1||intervalSeconds>3600||replyTimeoutMillis<100||replyTimeoutMillis>=intervalSeconds*1000L)throw new IllegalArgumentException("Session/timing");
  session=master?masterSession:0;interval=intervalSeconds*1000L;replyTimeout=replyTimeoutMillis;
 }
 private void time(long now){if(now<0||now<lastNow)throw new IllegalArgumentException("Monotonic clock");lastNow=now;}
 /** Master creates exactly one measurement and one Ping per scheduled exchange. */
 public Transmission ping(long now,Fix own){
  time(now);if(!master)throw new IllegalStateException("Slave cannot send Ping");
  if(!pending.isEmpty()){Measurement previous=pending.values().iterator().next();if(!previous.complete)throw new IllegalStateException("Previous exchange pending");if(now<previous.startedAt+interval)throw new IllegalStateException("Interval not elapsed");}
  if(nextSequence>0xffffffffL)throw new IllegalStateException("Start a new session before sequence wrap");
  LocationPacket p=packet(LocationPacket.PING,1,session,nextSequence++,own);p.ackSequence=lastPongSequence;signal(p,lastPongSignal);
  Measurement m=new Measurement(session,p.sequence,now,now+replyTimeout,1,own);pending.clear();pending.put(p.sequence,m);return new Transmission(m,p.encode());
 }
 /** Invalid, duplicate, expired, foreign-session and out-of-order packets are ignored. */
 public Reception receive(byte[] bytes,long now,Fix own,Signal receivedSignal){
  time(now);if(receivedSignal==null)throw new IllegalArgumentException("Packet signal required");
  LocationPacket p;try{p=LocationPacket.decode(bytes);}catch(IllegalArgumentException e){return null;}
  if(p.kit!=kit||p.session==0||p.sequence==0)return null;
  if(master){
   if(p.type!=LocationPacket.PONG||p.session!=session||p.ackSequence!=p.sequence)return null;
   Measurement m=pending.get(p.sequence);if(m==null||m.complete||now>=m.deadline)return null;
   m.received=true;m.receivedAt=now;m.rxSignal=receivedSignal;m.peer=fix(p);m.confirmed=true;m.confirmedAt=now;
   m.txSignal=p.peerSignalValid?new Signal(p.peerRssiDeciDbm/10.0,p.peerSnrQuarterDb/4.0):null;m.complete=true;
   lastPongSequence=p.sequence;lastPongSignal=receivedSignal;return new Reception(m,null);
  }
  if(p.type!=LocationPacket.PING||p.ackSequence>=p.sequence)return null;
  if(session!=p.session){
   if(retiredSessions.contains(p.session))return null;
   if(session!=0){if(retiredSessions.size()>=32)throw new IllegalStateException("Start a new test to accept more peer sessions");retiredSessions.add(session);}
   for(Measurement m:pending.values())m.complete=true;
   pending.clear();session=p.session;lastPingSequence=0;
  }
  if(p.sequence<=lastPingSequence)return null;
  Measurement previous=pending.get(p.ackSequence);
  if(previous!=null&&!previous.complete&&now<previous.deadline){previous.confirmed=true;previous.confirmedAt=now;previous.txSignal=p.peerSignalValid?new Signal(p.peerRssiDeciDbm/10.0,p.peerSnrQuarterDb/4.0):null;previous.complete=true;}
  lastPingSequence=p.sequence;
  Measurement m=new Measurement(session,p.sequence,now,now+interval+replyTimeout,0,own);m.received=true;m.receivedAt=now;m.rxSignal=receivedSignal;m.peer=fix(p);
  // Complete rows remain available to the caller; only pending acknowledgements are retained.
  pending.values().removeIf(v->v.complete);
  if(pending.size()>=64)throw new IllegalStateException("Advance acknowledgement deadlines");
  pending.put(p.sequence,m);
  LocationPacket pong=packet(LocationPacket.PONG,0,session,p.sequence,own);pong.ackSequence=p.sequence;signal(pong,receivedSignal);
  return new Reception(m,pong.encode());
 }
 /** Returned rows must be persisted once. A miss always retains null signal evidence. */
 public List<Measurement> advance(long now){time(now);List<Measurement> expired=new ArrayList<>();for(Measurement m:pending.values())if(!m.complete&&now>=m.deadline){m.complete=true;expired.add(m);}return expired;}
 private LocationPacket packet(int type,int role,long session,long sequence,Fix own){
  if(own==null)throw new IllegalArgumentException("GPS snapshot required");LocationPacket p=new LocationPacket();p.type=type;p.role=role;p.kit=kit;p.session=session;p.sequence=sequence;p.utcSeconds=own.utcSeconds;p.gpsValid=own.valid;p.latitude=own.latitude;p.longitude=own.longitude;p.accuracyDecimetres=own.valid?(int)Math.min(65534,Math.round(own.accuracy*10)):65535;return p;
 }
 private static void signal(LocationPacket p,Signal s){if(s!=null){p.peerSignalValid=true;p.peerRssiDeciDbm=(int)Math.round(s.rssi*10);p.peerSnrQuarterDb=(int)Math.round(s.snr*4);}}
 private static Fix fix(LocationPacket p){return p.gpsValid?new Fix(p.latitude,p.longitude,p.accuracyDecimetres==65535?6553.5:p.accuracyDecimetres/10.0,p.utcSeconds,true):Fix.unknown(p.utcSeconds);}
}
