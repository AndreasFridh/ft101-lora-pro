package se.ft101.walktest;

import java.util.*;

/** Schedules AP exchanges and retains mutable rows until their ACK deadline. */
public final class AndreasTest {
 public static final class Row {
  public final String id;
  public final long startedAt;
  public final LocationExchange.Fix own;
  public LocationExchange.Measurement measurement;
  public boolean missed,complete,persisted;
  private final long deadline;
  private Row(String id,long now,long deadline,LocationExchange.Fix own){this.id=id;startedAt=now;this.deadline=deadline;this.own=own;}
  public boolean received(){return measurement!=null&&measurement.received;}
  public boolean confirmed(){return measurement!=null&&measurement.confirmed;}
 }
 public static final class Update {
  public final List<Row> changed=new ArrayList<>();
  public final List<byte[]> transmit=new ArrayList<>();
  public boolean accepted;
  private void change(Row row){if(!changed.contains(row))changed.add(row);}
 }
 private final LocationExchange engine;
 private final boolean master;
 private final long interval;
 private final int timeout;
 private final LinkedHashMap<String,Row> rows=new LinkedHashMap<>();
 private final LinkedHashSet<String> closed=new LinkedHashSet<>();
 private long nextPing=-1,peerSession,expectedSequence;
 private boolean ready;
 public AndreasTest(String kit,boolean master,long session,int interval,int timeout){
  engine=new LocationExchange(kit,master,session,interval,timeout);this.master=master;this.interval=interval*1000L;this.timeout=timeout;
 }
 public void ready(long now){if(ready)throw new IllegalStateException("Already ready");ready=true;if(master)nextPing=now;}
 private Row add(LocationExchange.Measurement m){
  String id=m.session+":"+m.sequence;Row row=rows.get(id);
  if(row==null){row=new Row(id,m.startedAt,m.deadline,m.own);rows.put(id,row);}
  row.measurement=m;row.missed=false;return row;
 }
 private void finalizeRows(Update result,long now){
  engine.advance(now);
  for(Row row:rows.values()){
   if(!row.complete&&(row.measurement!=null?row.measurement.complete:now>=row.deadline)){
    row.complete=true;closed.add(row.id);result.change(row);
   }
  }
  while(closed.size()>256)closed.remove(closed.iterator().next());
  rows.values().removeIf(row->row.persisted&&row.complete);
 }
 public Update tick(long now,LocationExchange.Fix fix){
  Update result=new Update();if(!ready)return result;finalizeRows(result,now);
  if(nextPing>=0&&now>=nextPing){
   // Skip elapsed scheduling slots explicitly; never burst catch-up RF packets.
   if(master){
    LocationExchange.Transmission tx=engine.ping(now,fix);Row row=add(tx.measurement);
    result.change(row);result.transmit.add(tx.bytes);nextPing=now+interval;
   }else{
    String id=peerSession+":"+expectedSequence++;
    Row row=new Row(id,now,now+timeout,fix);row.missed=true;rows.put(id,row);result.change(row);nextPing=now+interval;
   }
  }
  return result;
 }
 public Update receive(byte[] packet,long now,LocationExchange.Fix fix,LocationExchange.Signal signal){
  Update result=new Update();if(!ready)return result;
  finalizeRows(result,now);
  LocationPacket p;try{p=LocationPacket.decode(packet);}catch(IllegalArgumentException e){return result;}
  if(closed.contains(p.session+":"+p.sequence))return result;
  LocationExchange.Reception reception=engine.receive(packet,now,fix,signal);if(reception==null)return result;
  result.accepted=true;Row row=add(reception.measurement);result.change(row);
  if(!master){
   // The first valid Ping establishes the Slave's expected receive cadence.
   peerSession=p.session;expectedSequence=p.sequence+1;nextPing=now+interval;
  }
  if(reception.response!=null)result.transmit.add(reception.response);
  finalizeRows(result,now);return result;
 }
 public Update stop(long now){
  Update result=new Update();ready=false;
  for(Row row:rows.values())if(!row.complete){row.complete=true;if(row.measurement!=null)row.measurement.complete=true;result.change(row);}
  return result;
 }
}
