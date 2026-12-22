package se.ft101.walktest;
import java.nio.file.*;import java.util.*;
public class PacketWindowsTest {
 static void check(boolean c,String m){if(!c)throw new AssertionError(m);}
 static PacketWindows.Window closed(PacketWindows p,long at){p.advance(at);return p.windows().get(p.windows().size()-2);}
 public static void main(String[] args)throws Exception{
  PacketWindows p=new PacketWindows(10,false);p.begin(0,0,0,500,0);
  p.observe(3000,1,1,500,0);check(p.advance(9999).isEmpty(),"no point at every poll");check(p.advance(12000).stream().noneMatch(x->x.complete),"response allowance delays completion, not scheduled points");
  PacketWindows.Window w=closed(p,13000);check(w.rxPercent==100&&w.replyPercent==0,"TX alone does not confirm delivery");
  p.observe(16000,2,2,501,0);w=closed(p,23000);check(w.replyPercent==100,"peer report confirms reception");
  for(long t=33000;t<=73000;t+=10000)w=closed(p,t);check(w.rxPercent==0&&w.replyPercent==0,"frozen counters become red");
  p.observe(76000,9,9,510,0);w=closed(p,83000);check(w.rxPercent==100&&w.replyPercent==100,"recovery changes only current interval");
  check(!p.windows().get(6).reply,"old missed interval not repainted after counter jump");
  p.advance(93000,false);check(p.windows().get(p.windows().size()-2).rxPercent==null,"radio disconnect unknown");
  p.observe(96000,0,0,0,1);w=closed(p,103000);check(w.epoch==1&&w.measured==1,"reset begins independent score");
  PacketWindows shortTest=new PacketWindows(1,true);shortTest.begin(0,1,1,1,0);
  shortTest.observe(1000,2,2,2,0);shortTest.observe(2000,3,3,3,0);shortTest.advance(3250);
  check(shortTest.windows().stream().filter(x->x.complete&&x.rx).count()==3,"each one-second reception gets its own point");
  shortTest.advance(5250);check(!shortTest.windows().get(3).rx&&!shortTest.windows().get(4).rx,"one-second missed intervals remain separate");
  shortTest.observe(5500,4,4,4,0);check(!shortTest.windows().get(3).rx&&shortTest.active().rx,"recovery cannot repaint missed points");
  PacketWindows early=new PacketWindows(1,true);early.begin(300,1,1,1,0);early.observe(850,2,2,2,0);check(early.windows().size()==2,"short initial firmware clock interval does not collapse packets");
  PacketWindows bench=new PacketWindows(1,true);long at=0,received=0;boolean begun=false;
  for(String line:Files.readAllLines(Paths.get("work/ft101-app/tests/short-interval-fixture.txt"))){String[] v=line.split(",");if(!v[1].equals("3"))continue;at=Long.parseLong(v[0]);long rx=Long.parseLong(v[5]),sent=Long.parseLong(v[2]),peer=Long.parseLong(v[3]);received=rx;if(!begun){bench.begin(at,rx,sent,peer,0);begun=true;}else bench.observe(at,rx,sent,peer,0);}
  bench.advance(at+1250);long mapped=bench.windows().stream().filter(x->x.complete&&x.rx).count();check(mapped==received,"synthetic one-second packets map separately: "+mapped+" vs "+received);
  PacketWindows longRun=new PacketWindows(1,true);longRun.begin(0,0,0,0,0);long lastClosed=-1;
 for(int second=1;second<=50000;second++){
  for(PacketWindows.Window window:longRun.observe(second*1000L,second,second,second,0))if(window.complete){
   check(window.id==lastClosed+1,"long run closes each interval once in order");lastClosed=window.id;
  }
 }
 check(lastClosed>49990&&longRun.windows().size()<270,"long run retains only a small window tail");
 if(args.length>0){List<String> lines=Files.readAllLines(Paths.get(args[0]));String[] heads=lines.get(0).split(",");Map<String,Integer> ix=new HashMap<>();for(int i=0;i<heads.length;i++)ix.put(heads[i],i);PacketWindows replay=new PacketWindows(10,false);long first=0,last=0;int polls=0;for(String line:lines.subList(1,lines.size())){String[] v=line.split(",");if(!v[ix.get("radio_state")].equals("3"))continue;long now=Long.parseLong(v[ix.get("epoch_ms")]),rx=Long.parseLong(v[ix.get("up_ok_total")]),tx=Long.parseLong(v[ix.get("down_sent_total")]),reply=Long.parseLong(v[ix.get("down_ok_total")]);if(first==0){first=now;replay.begin(now,rx,tx,reply,0);}else replay.observe(now,rx,tx,reply,0);last=now;polls++;}replay.advance(last);long red=replay.windows().stream().filter(x->x.complete&&x.rxPercent!=null&&x.rxPercent==0).count();check(red>0,"real antenna disconnect reaches 0%");check(replay.windows().size()<polls/2,"real replay has sparse points");System.out.println("Real walk replay: "+polls+" polls -> "+replay.windows().size()+" expected exchange points; "+red+" red intervals");}
  System.out.println("Packet interval tests passed: timing, waiting, TX confirmation, loss, recovery, reset and radio disconnect");
 }
}
