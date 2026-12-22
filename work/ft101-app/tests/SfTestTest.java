package se.ft101.walktest;
import java.util.*;

public final class SfTestTest {
 static final long BASE=1700000000000L;
 static final LocationExchange.Fix FIX=new LocationExchange.Fix(62,15,5,1700000000,true);
 static final LocationExchange.Signal SIGNAL=new LocationExchange.Signal(-113,-8);
 static void check(boolean value,String text){if(!value)throw new AssertionError(text);}
 static final class Event {long at;byte[] bytes;boolean toMaster;Event(long at,byte[] bytes,boolean toMaster){this.at=at;this.bytes=bytes;this.toMaster=toMaster;}}
 static final class Bench {
  SfTest master,slave;int masterSf=12,slaveSf=12;long now=BASE;
  final Map<String,SfTest.Row> masterRows=new LinkedHashMap<>(),slaveRows=new LinkedHashMap<>();
  final List<SfPacket> sent=new ArrayList<>();final PriorityQueue<Event> events=new PriorityQueue<>(Comparator.comparingLong(e->e.at));
  long slaveLag,slaveRetuneDelay,slaveReadyAt;
  int slaveRequestedSf=12;
  boolean dropWarmup,dropLow,dropAdaptiveAnchor,dropEleven,dropAll,probe;
  Bench(int mode){master=new SfTest("123456",true,42,mode,10,869525000);slave=new SfTest("123456",false,43,mode,10,869525000);master.ready();slave.ready();}
  void update(SfTest.Update u,boolean fromMaster){if(fromMaster)masterSf=u.radioSf;else if(slaveRetuneDelay==0)slaveSf=u.radioSf;
   else if(slaveRequestedSf!=u.radioSf){slaveRequestedSf=u.radioSf;slaveReadyAt=now+slaveRetuneDelay;}
   for(SfTest.Row r:u.changed){(fromMaster?masterRows:slaveRows).put(r.id,r);if(r.complete)r.persisted=true;}
   for(byte[] bytes:u.transmit){SfPacket p=SfPacket.decode(bytes);sent.add(p);if(dropAll||dropWarmup&&p.sequence==0||dropLow&&p.sf<12||dropEleven&&p.sf==11||dropAdaptiveAnchor&&p.type==SfPacket.PING&&p.sequence==5)continue;events.add(new Event(now+Math.round(SfTest.airtime(p.sf)*1000),bytes,!fromMaster));}
  }
  void until(long duration){long end=BASE+duration;for(;now<=end;now+=100){if(slaveRetuneDelay>0&&now>=slaveReadyAt)slaveSf=slaveRequestedSf;update(master.tick(now,FIX,masterSf,probe),true);update(slave.tick(now-slaveLag,FIX,slaveSf),false);while(!events.isEmpty()&&events.peek().at<=now){Event e=events.remove();SfPacket p=SfPacket.decode(e.bytes);int sf=e.toMaster?masterSf:slaveSf;if(p.sf!=sf)continue;update((e.toMaster?master:slave).receive(e.bytes,e.toMaster?now:now-slaveLag,FIX,SIGNAL,sf),e.toMaster);}}}
 }
 public static void main(String[] args){
  Bench sweep=new Bench(SfPacket.SWEEP);sweep.until(100000);
  Set<String> unique=new HashSet<>();for(SfPacket p:sweep.sent)check(unique.add(p.type+":"+p.session+":"+p.sequence),"completed slots never retransmit");
  check(sweep.master.periodSeconds()==60,"fast sweep is six 10-second slots");
  for(int sf=7;sf<=12;sf++){final int f=sf;check(sweep.masterRows.values().stream().anyMatch(r->r.sequence>0&&r.sf==f&&r.received&&r.confirmed),"Master measures SF"+sf);check(sweep.slaveRows.values().stream().anyMatch(r->r.sequence>0&&r.sf==f&&r.received),"Slave measures SF"+sf);}
  for(SfPacket p:sweep.sent){byte[] frame=p.encode();check(frame[0]=='A'&&frame[1]=='P'&&frame[2]==2,"SF frames pass the installed firmware's AP header filter");String hex=RawRadio.send(frame).substring(8);check(RawRadio.receive("+AP:RX,44,-113,-8,"+hex)!=null,"existing AP transport carries SF frames");try{LocationPacket.decode(frame);throw new AssertionError("fixed v1 accepted an SF v2 frame");}catch(IllegalArgumentException expected){}}
  byte[] bad=sweep.sent.get(0).encode();bad[30]^=1;try{SfPacket.decode(bad);throw new AssertionError("bad CRC accepted");}catch(IllegalArgumentException expected){}
  Bench clockSkew=new Bench(SfPacket.SWEEP);clockSkew.slaveLag=900;clockSkew.slaveRetuneDelay=400;clockSkew.until(90000);
  check(clockSkew.masterRows.values().stream().filter(r->r.sequence>0&&r.cycle==0&&r.confirmed).count()==6,"peer with a 900 ms clock lag and 400 ms retune can receive every first-sweep slot");
  Bench loss=new Bench(SfPacket.SWEEP);loss.dropLow=true;loss.until(110000);
  check(loss.masterRows.values().stream().anyMatch(r->r.sf==7&&r.complete&&!r.received&&r.rx==null),"misses have no invented RSSI");
  check(loss.masterRows.values().stream().anyMatch(r->r.sequence>0&&r.sf==12&&r.confirmed),"SF12 recovers without successful lower-SF replies");
  loss.dropLow=false;loss.until(180000);check(loss.masterRows.values().stream().anyMatch(r->r.cycle>=1&&r.sf==7&&r.confirmed),"next sweep recovers SF7");
  for(int mode:new int[]{SfPacket.SWEEP,SfPacket.ADAPTIVE}){
   Bench reduced=new Bench(mode);reduced.until(200);
   long epoch=reduced.sent.get(0).epoch*1000-BASE,period=reduced.master.periodSeconds()*1000;
   int phases=mode==SfPacket.SWEEP?6:2,sf12=mode==SfPacket.SWEEP?phases:1;
   reduced.until(epoch+10000);reduced.probe=true;reduced.dropAll=true;
   reduced.until(epoch+period-1);
   check(reduced.sent.stream().filter(p->p.type==SfPacket.PING&&p.sequence>0&&p.sequence<=phases).count()==phases,"mid-cycle loss preserves the current full cycle");
   reduced.until(epoch+2*period-1);
   check(reduced.masterRows.values().stream().filter(r->r.cycle==1).allMatch(r->r.sequence==phases+sf12),"reduced cycle records only the shared SF12 slot");
   check(reduced.sent.stream().filter(p->p.type==SfPacket.PING&&p.sequence>phases&&p.sequence<=2*phases).count()==1,"one SF12 probe per reduced cycle");
   reduced.dropAll=false;
   long rescue=epoch+2*period+(sf12-1)*10000L;
   reduced.until(rescue+7400);
   check(reduced.masterRows.values().stream().anyMatch(r->r.cycle==2&&r.sf==12&&r.confirmed),"same SF12 rendezvous restores contact");
   reduced.probe=false;reduced.until(epoch+3*period-1);
   check(reduced.masterRows.values().stream().filter(r->r.cycle==2).count()==1,"recovery does not change pace partway through a cycle");
   reduced.until(epoch+4*period-1);
   check(reduced.masterRows.values().stream().filter(r->r.cycle==3&&r.confirmed).count()==phases,"next cycle resumes measuring every slot");
  }
  Bench late=new Bench(SfPacket.SWEEP);late.dropWarmup=true;late.until(170000);check(late.slave.synced(),"late Slave acquires plan at SF12");check(late.masterRows.values().stream().anyMatch(r->r.cycle>=1&&r.sf==7&&r.confirmed),"late join stays on the common schedule");
  Bench adaptive=new Bench(SfPacket.ADAPTIVE);adaptive.dropEleven=true;adaptive.until(260000);
  check(adaptive.sent.stream().anyMatch(p->p.type==SfPacket.PING&&p.sf==11),"two successes try a lower SF");
  check(adaptive.sent.stream().anyMatch(p->p.type==SfPacket.PING&&p.sequence>=7&&p.sf==12&&p.nextSf==12),"failed lower-SF probe returns to SF12");
  Bench noAnchor=new Bench(SfPacket.ADAPTIVE);noAnchor.dropAdaptiveAnchor=true;noAnchor.until(210000);
  check(noAnchor.slaveRows.values().stream().noneMatch(r->r.sequence==6),"missing adaptive plan never fabricates a lower-SF probe");
  check(noAnchor.masterRows.values().stream().anyMatch(r->r.sequence==7&&r.confirmed),"next SF12 rendezvous recovers a missed plan");
  SfTest slow=new SfTest("123456",true,42,SfPacket.SWEEP,10,867100000);check(slow.periodSeconds()>=450,"1% band uses visible longer cycle");
  check(SfTest.airtime(12)*2>4&&SfTest.airtime(7)*2<.2,"timeout is based on actual frame airtime");
  SfTest.Update stopped=sweep.master.stop();check(sweep.master.tick(BASE+999999,FIX,12).transmit.isEmpty(),"Stop prevents future probes");
  System.out.println("SF tests passed: 44-byte codec/CRC, all SFs, loss/rescue, late join, adaptive lowering/fallback, lost plans, airtime pacing and Stop.");
 }
}
