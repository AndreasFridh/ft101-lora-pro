package se.ft101.walktest;
import java.util.*;

/** Common timed slots, explicit SF12 rendezvous, and bounded per-cycle RF airtime. */
public final class SfTest {
 private static final long RETUNE_GUARD_MS=2000;
 public static final class Row {
  public final String id;public final long sequence,startedAt,deadline,cycle;public final int sf;
  public final LocationExchange.Fix own;public LocationExchange.Fix peer;public LocationExchange.Signal rx,tx;
  public boolean received,confirmed,complete,persisted,sent;
  Row(long session,long sequence,long at,long deadline,long cycle,int sf,LocationExchange.Fix own){id=session+":sf:"+sequence;this.sequence=sequence;startedAt=at;this.deadline=deadline;this.cycle=cycle;this.sf=sf;this.own=own;}
 }
 public static final class Update {
  public final List<Row> changed=new ArrayList<>();public final List<byte[]> transmit=new ArrayList<>();
  public int radioSf=12;public boolean accepted;public String warning="";
  void change(Row row){if(!changed.contains(row))changed.add(row);}
 }
 private final boolean master;private final int mode,step;private final long kit,period;private final double duty;
 private long session,epoch,lastSequence=-1,lastAck,probeCycle=-1,checkedCycle=-1;private LocationExchange.Signal lastSignal;private boolean ready,stopped,warmupSent;
 private int candidate=12,nextCandidate=12,successes;private long candidateCycle=-1,planCycle=-1;
 private final LinkedHashMap<Long,Row> rows=new LinkedHashMap<>();private final Set<Long> retired=new HashSet<>();private final LinkedHashSet<Long> closed=new LinkedHashSet<>();
 public SfTest(String kit,boolean master,long session,int mode,int step,long frequency){
  this.kit=LocationPacket.kitHash(kit);this.master=master;this.mode=mode;this.step=step;this.session=master?session:0;
  if(session<=0||session>0xffffffffL||mode!=SfPacket.SWEEP&&mode!=SfPacket.ADAPTIVE||step<10||step>120)throw new IllegalArgumentException("SF test settings");
  duty=frequency>=869462500&&frequency<=869587500?.1:frequency>=865062500&&frequency<=868537500||frequency>=869762500&&frequency<=869937500?.01:.001;
  double airtime=0;if(mode==SfPacket.SWEEP)for(int sf=7;sf<=12;sf++)airtime+=airtime(sf);else airtime=2*airtime(12);
  // Each radio transmits at most once per measurement slot. Account for the worst SF.
  long cycles=(long)Math.floor(3600*duty/airtime);
  period=Math.max((mode==SfPacket.SWEEP?6:2)*step,cycles>0?(long)Math.ceil(3600.0/cycles)+2:(long)Math.ceil(airtime/duty)+3)*1000L;
 }
 public static double airtime(int sf){int de=sf>=11?1:0;double symbols=8+Math.max(0,Math.ceil((8*44-4*sf+28+16)/(4.0*(sf-2*de)))*5);return (8+4.25+symbols)*Math.pow(2,sf)/125000;}
 public void ready(){ready=true;}
 public boolean synced(){return epoch!=0;}
 public long periodSeconds(){return period/1000;}
 public int mode(){return mode;}
 private long cycle(long now){return epoch==0||now<epoch*1000?-1:(now-epoch*1000)/period;}
 private int phase(long now){long cycle=cycle(now);return cycle<0?-1:(int)((now-epoch*1000-cycle*period)/(step*1000L));}
 private int phases(){return mode==SfPacket.SWEEP?6:2;}
 private long slotAt(long sequence){if(sequence==0)return (epoch-(long)Math.ceil(airtime(12)/duty)-4)*1000;long n=sequence-1;return epoch*1000+(n/phases())*period+(n%phases())*step*1000L;}
 private int desired(long now){int phase=phase(now);if(phase<0||phase>=phases())return 12;return mode==SfPacket.SWEEP?7+phase:phase==0?12:candidate;}
 private Row row(long seq,long at,int sf,long now,LocationExchange.Fix fix){Row row=rows.get(seq);if(row==null){long deadline=at+step*1000L-500;if(!master){long next=seq==0?epoch*1000:slotAt(seq+1);deadline=Math.max(deadline,next+Math.round(2*airtime(12)*1000)+1800);}row=new Row(session,seq,at,deadline,Math.max(0,(seq-1)/phases()),sf,fix);rows.put(seq,row);}return row;}
 private void expire(Update u,long now){for(Row row:rows.values())if(!row.complete&&now>=row.deadline){row.complete=true;u.change(row);if(master&&mode==SfPacket.ADAPTIVE&&row.sequence>0&&(row.sequence-1)%2==1){if(row.received&&row.confirmed){if(++successes>=2){nextCandidate=Math.max(7,candidate-1);successes=0;}}else{nextCandidate=12;successes=0;}}}rows.values().removeIf(r->{if(r.persisted&&r.complete){closed.add(r.sequence);return true;}return false;});while(closed.size()>256)closed.remove(closed.iterator().next());}
 public Update tick(long now,LocationExchange.Fix fix,int configuredSf){return tick(now,fix,configuredSf,false);}
 public Update tick(long now,LocationExchange.Fix fix,int configuredSf,boolean probeOnly){Update u=new Update();if(!ready||stopped)return u;expire(u,now);
  if(master&&epoch==0){epoch=now/1000+(duty<=.01?period/1000:(long)Math.ceil(airtime(12)/duty)+4);Row r=row(0,now,12,now,fix);u.change(r);if(configuredSf==12&&!warmupSent){warmupSent=true;r.sent=true;u.transmit.add(packet(SfPacket.PING,r,fix,null).encode());}u.radioSf=12;return u;}
  long cyc=cycle(now);int phase=phase(now);if(mode==SfPacket.ADAPTIVE&&cyc>=0&&cyc!=candidateCycle){candidateCycle=cyc;if(master)candidate=nextCandidate;}
  // Decide once per cycle, preserving the shared SF12 rendezvous and its sequence.
  if(master&&cyc>=0&&checkedCycle!=cyc){checkedCycle=cyc;probeCycle=phase==0&&probeOnly?cyc:-1;}
  final boolean probing=isProbing(now);
  u.radioSf=probing?12:desired(now);if(cyc<0||phase>=phases())return u;
  if(probing){
   if(phase!=(mode==SfPacket.SWEEP?5:0))return u;
  }
  if(!master&&mode==SfPacket.ADAPTIVE&&phase==1&&planCycle!=cyc){u.radioSf=12;return u;}
  long seq=cyc*phases()+phase+1,at=slotAt(seq);if(closed.contains(seq))return u;Row r=row(seq,at,u.radioSf,now,fix);if(seq>lastSequence){lastSequence=seq;u.change(r);}
  long latest=at+step*1000L-Math.round(2*airtime(r.sf)*1000)-1200;
  // Leave time for the peer clock and STOP/READY sequence before the first symbol.
  if(master&&!r.sent&&configuredSf==r.sf&&now>=at+RETUNE_GUARD_MS&&now<=latest){r.sent=true;u.change(r);u.transmit.add(packet(SfPacket.PING,r,fix,null).encode());}
  return u;
 }
 private SfPacket packet(int type,Row row,LocationExchange.Fix fix,LocationExchange.Signal signal){SfPacket p=new SfPacket();p.type=type;p.mode=mode;p.sf=row.sf;p.nextSf=candidate;p.step=step;p.kit=kit;p.session=session;p.sequence=row.sequence;p.epoch=epoch;p.ack=type==SfPacket.PONG?row.sequence:lastAck;
  p.gpsValid=fix.valid;p.lat=fix.latitude;p.lon=fix.longitude;p.accuracy=fix.valid?(int)Math.min(254,Math.round(fix.accuracy)):255;LocationExchange.Signal s=signal!=null?signal:lastSignal;p.signalValid=s!=null;if(s!=null){p.rssi=s.rssi;p.snr=s.snr;}return p;
 }
 public Update receive(byte[] bytes,long now,LocationExchange.Fix fix,LocationExchange.Signal signal,int configuredSf){Update u=new Update();u.radioSf=configuredSf>0?configuredSf:12;if(!ready||stopped)return u;expire(u,now);
  SfPacket p;try{p=SfPacket.decode(bytes);}catch(IllegalArgumentException e){return u;}if(p.kit!=kit||p.sf!=configuredSf)return u;
  if(p.mode!=mode||p.step!=step){u.warning="Both phones need the same SF test mode and step duration.";return u;}
  if(master){if(p.type!=SfPacket.PONG||p.session!=session||p.epoch!=epoch||p.ack!=p.sequence)return u;Row r=rows.get(p.sequence);if(r==null||r.complete||!r.sent||r.sf!=p.sf)return u;
   r.received=true;r.confirmed=true;r.rx=signal;r.tx=p.signalValid?new LocationExchange.Signal(p.rssi,p.snr):null;r.peer=peer(p);r.complete=true;lastAck=p.sequence;lastSignal=signal;u.change(r);u.accepted=true;
   if(mode==SfPacket.ADAPTIVE&&r.sequence>0&&(r.sequence-1)%2==1){if(++successes>=2){nextCandidate=Math.max(7,candidate-1);successes=0;}}return u;
  }
  if(p.type!=SfPacket.PING)return u;
  if(session!=p.session){if(p.sf!=12||retired.contains(p.session))return u;if(session!=0){if(retired.size()>=32){u.warning="Restart the SF test to accept another Master session.";return u;}retired.add(session);}for(Row r:rows.values())if(!r.complete){r.complete=true;u.change(r);}rows.clear();closed.clear();session=p.session;epoch=p.epoch;lastSequence=-1;candidate=p.nextSf;candidateCycle=cycle(now);}
  if(closed.contains(p.sequence))return u;
  if(p.epoch!=epoch||p.sequence<lastSequence||p.sequence>0&&p.sf!=desired(now))return u;
  long at=p.sequence==0?now:slotAt(p.sequence);if(p.sequence>0&&(now<at||now>=at+step*1000L-500))return u;
  Row previous=rows.get(p.ack);if(previous!=null&&previous.sequence!=p.sequence&&!previous.complete&&p.signalValid){previous.confirmed=true;previous.tx=new LocationExchange.Signal(p.rssi,p.snr);previous.complete=true;u.change(previous);}
  Row r=row(p.sequence,at,p.sf,now,fix);if(r.received||r.complete)return u;
  if(mode==SfPacket.ADAPTIVE&&p.sf==12&&(p.sequence==0||(p.sequence-1)%2==0)){candidate=p.nextSf;candidateCycle=cycle(now);planCycle=cycle(now);}
  r.received=true;r.rx=signal;r.peer=peer(p);r.sent=true;lastSequence=Math.max(lastSequence,p.sequence);u.change(r);u.transmit.add(packet(SfPacket.PONG,r,fix,signal).encode());u.accepted=true;u.radioSf=desired(now);return u;
 }
 private static LocationExchange.Fix peer(SfPacket p){return p.gpsValid?new LocationExchange.Fix(p.lat,p.lon,p.accuracy,0,true):LocationExchange.Fix.unknown(0);}
 public Update stop(){stopped=true;Update u=new Update();for(Row r:rows.values())if(!r.complete){r.complete=true;u.change(r);}return u;}
 public boolean isProbing(long now){return master&&probeCycle>=0&&probeCycle==cycle(now);}
 public String status(long now){if(isProbing(now))return "SF12 · Reduced probing";if(epoch==0)return "SF12 · Waiting for Master";if(now<epoch*1000)return "SF12 · Starts in "+((epoch*1000-now+999)/1000)+" s";int phase=phase(now);long cyc=cycle(now);if(phase>=phases())return "SF12 · Airtime pause "+((epoch*1000+(cyc+1)*period-now+999)/1000)+" s";if(!master&&mode==SfPacket.ADAPTIVE&&phase==1&&planCycle!=cyc)return "SF12 · Waiting for sync";return "SF"+desired(now)+" · "+(mode==SfPacket.SWEEP?"Sweep ":"Adaptive ")+(cyc+1);}
}
