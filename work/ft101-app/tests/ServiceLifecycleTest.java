package se.ft101.walktest;

import android.content.Intent;
import android.os.SystemClock;
import java.io.*;
import java.lang.reflect.*;
import org.json.JSONObject;

/** Executes the production service with only Android scheduling/I/O boundaries stubbed. */
public final class ServiceLifecycleTest {
 private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 private static Object get(TestService service,String name)throws Exception{Field f=TestService.class.getDeclaredField(name);f.setAccessible(true);return f.get(service);}
 private static void set(TestService service,String name,Object value)throws Exception{Field f=TestService.class.getDeclaredField(name);f.setAccessible(true);f.set(service,value);}
 private static void call(TestService service,String name,Class<?> type,Object argument)throws Exception{Method m=TestService.class.getDeclaredMethod(name,type);m.setAccessible(true);m.invoke(service,argument);}
 private static void call(TestService service,String name)throws Exception{Method m=TestService.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(service);}
 private static final LocationExchange.Fix FIX=new LocationExchange.Fix(63,15,4,1700000000,true);
 public static void main(String[] args)throws Exception{
  TestService linkService=new TestService();StringWriter journal=new StringWriter();
  set(linkService,"runEvents",new BufferedWriter(journal));set(linkService,"interval",10);
  SystemClock.now=100;call(linkService,"beginLink");
  check(linkService.snapshot().contains("\"link\":\"waiting\""),"no local radio activity can establish a peer link");
  SystemClock.now=150;call(linkService,"peerSeen");
  SystemClock.now=30149;call(linkService,"checkLink");
  check(linkService.snapshot().contains("\"link\":\"linked\""),"loss threshold runs from the last peer packet");
  SystemClock.now++;call(linkService,"checkLink");call(linkService,"checkLink");
  check(linkService.snapshot().contains("\"link\":\"lost\""),"link loss is reported after the complete silence interval");
  call(linkService,"peerSeen");
  check(linkService.snapshot().contains("\"linkAge\":0,"),"accepted packet restores the link and resets its age");
  call(linkService,"finishBecause",String.class,"Radio disconnected unexpectedly");
  String[] lifecycle=journal.toString().trim().split("\\r?\\n");
  check(lifecycle.length==5,"one event per start/establish/loss/recovery/stop");
  check(lifecycle[2].contains("\"event\":\"link_lost\"")&&lifecycle[3].contains("\"event\":\"link_restored\""),"journal keeps transitions in order");
  check(lifecycle[4].contains("\"detail\":\"Radio disconnected unexpectedly\""),"journal retains the stop reason");
  TestService service=new TestService();StringWriter commands=new StringWriter(),rows=new StringWriter(),csv=new StringWriter(),events=new StringWriter(),diagnostics=new StringWriter();
  set(service,"radio",new BufferedWriter(commands));set(service,"json",new BufferedWriter(rows));set(service,"csv",new BufferedWriter(csv));set(service,"raw",new BufferedWriter(events));set(service,"wake",new android.os.PowerManager.WakeLock());
  set(service,"connected",true);set(service,"andreas",true);set(service,"kit","123456");set(service,"role",1);
  set(service,"diagnostics",new BufferedWriter(diagnostics));set(service,"running",true);call(service,"pollRadio");check(commands.toString().isEmpty(),"active AP sessions never mix capability polls with packet commands");
  set(service,"andreas",false);call(service,"pollRadio");check(commands.toString().contains("AT+PINGPONG?"),"compatible sessions retain counter polling");commands.getBuffer().setLength(0);
  set(service,"andreas",true);set(service,"running",false);int beforeIdle=diagnostics.getBuffer().length();call(service,"pollRadio");call(service,"receive",String.class,"+AP:CAP,1,44");check(diagnostics.getBuffer().length()==beforeIdle,"idle capability chatter is not logged");check(commands.toString().contains("AP+CAP?"),"idle AP capability check remains available");commands.getBuffer().setLength(0);
  set(service,"awaitingStart",true);call(service,"pollRadio");check(commands.toString().isEmpty(),"polling cannot overlap AP initialization");
  AndreasTest custom=new AndreasTest("123456",true,42,10,3000);set(service,"custom",custom);set(service,"awaitingStart",true);
  call(service,"receive",String.class,"OK");check(!(Boolean)get(service,"running")&&(Boolean)get(service,"awaitingStart"),"generic OK cannot start AP mode");
  call(service,"receive",String.class,"+AP:QUEUED");check(!(Boolean)get(service,"running"),"QUEUED only accepts command");
  SystemClock.now=0;call(service,"receive",String.class,"+AP:READY");check((Boolean)get(service,"running")&&!(Boolean)get(service,"awaitingStart"),"READY starts AP session");
  SystemClock.now=0;AndreasTest.Update first=custom.tick(0,FIX);call(service,"customUpdate",AndreasTest.Update.class,first);
  check(commands.toString().contains("AP+SEND="),"service sends new raw protocol");
  call(service,"receive",String.class,"+AP:TX,OK");check(!first.changed.get(0).confirmed(),"local hardware TX cannot confirm peer");
  check(events.toString().contains("tx_requested")&&events.toString().contains("hardware_tx"),"outbound raw packet evidence logged");
  SystemClock.now=10000;AndreasTest.Update second=custom.tick(10000,FIX);call(service,"customUpdate",AndreasTest.Update.class,second);
  JSONObject current=(JSONObject)get(service,"current");long newest=current.getLong("time");
  // Repeating an already persisted old row must neither recreate it nor regress the card.
  call(service,"customUpdate",AndreasTest.Update.class,first);
  check(((JSONObject)get(service,"current")).getLong("time")==newest,"old completion cannot regress current card");
  call(service,"receive",String.class,"+PINGPONG:4,{0,0,0,0,0,0},{0,0,0,0,0,0}");check((Boolean)get(service,"running"),"compatible status ignored in AP mode");
  call(service,"stopTest");check(commands.toString().contains("AP+STOP")&&!commands.toString().contains("AT+PINGPONG=0"),"AP stop command used");
  check(rows.toString().trim().split("\n").length==2,"stop persists every pending row once");
  String activeFile=(String)get(service,"file");
  check(service.historyAfter(activeFile,99999,100000).equals("[]"),"history cursor beyond the end returns no duplicate data");
  check(service.historyAfter(activeFile,1,Long.MAX_VALUE).length()<service.historyAfter(activeFile,0,Long.MAX_VALUE).length(),"live history returns only new completions");
  call(service,"receive",String.class,"OK");check((Boolean)get(service,"awaitingStop"),"generic OK cannot confirm AP stop");
  call(service,"receive",String.class,"+AP:STOPPED");check(get(service,"json")==null&&get(service,"custom")==null,"STOPPED closes logs and scheduler");
  StringWriter pending=new StringWriter();SystemClock.now=11000;set(service,"json",new BufferedWriter(pending));set(service,"csv",new BufferedWriter(new StringWriter()));set(service,"raw",new BufferedWriter(new StringWriter()));
  custom=new AndreasTest("123456",true,99,10,3000);custom.ready(20000);set(service,"custom",custom);SystemClock.now=20000;set(service,"diagnosticsUntil",Long.MAX_VALUE);
  call(service,"customUpdate",AndreasTest.Update.class,custom.tick(20000,FIX));call(service,"finish");
  check(pending.toString().trim().split("\n").length==1,"unexpected disconnect flushes active row");
  call(service,"send",String.class,"AP+CAP?");call(service,"receive",String.class,"+AP:ERROR");call(service,"receive",String.class,"+AP:REJECT,LENGTH,107");
  check(diagnostics.toString().contains("+AP:ERROR")&&diagnostics.toString().contains("+AP:REJECT,LENGTH,107"),"trace retains detailed rejection after measurement logs close");
  check(((String)get(service,"warning")).contains("LENGTH,107")&&((String)get(service,"warning")).contains("AP+CAP?"),"rejection warning keeps firmware reason and last sent command");
  call(service,"receive",String.class,"+AP:CAP,1,44");check(((String)get(service,"warning")).contains("LENGTH,107"),"a later successful query cannot hide the rejection");
  int finalTrace=diagnostics.getBuffer().length();SystemClock.now+=4000;call(service,"pollRadio");call(service,"receive",String.class,"+AP:CAP,1,44");check(get(service,"diagnostics")==null&&diagnostics.getBuffer().length()==finalTrace,"stopped test closes diagnostics after its final response window");
  set(service,"andreas",false);call(service,"requestStart",Intent.class,new Intent().putExtra("protocolMode","andreas"));
  check(!(Boolean)get(service,"andreas"),"invalid settings preserve compatible mode");
  set(service,"andreas",true);set(service,"starting",true);set(service,"rawCapable",false);set(service,"rawCapabilityAt",1L);
  call(service,"receive",String.class,"ERROR");check(!(Boolean)get(service,"connected")&&((String)get(service,"warning")).contains("Andreas radio firmware"),"missing firmware capability blocks Start visibly");
  set(service,"andreas",false);
  call(service,"requestStart",Intent.class,new Intent().putExtra("kit","123456").putExtra("interval",0));check(((String)get(service,"warning")).contains("1 to 3600"),"native interval rejection is visible");
  long warningId=(Long)get(service,"warningId");call(service,"receive",String.class,"ERROR");check((Long)get(service,"warningId")>warningId&&((String)get(service,"warning")).contains("rejected"),"radio rejection has persistent warning");
  call(service,"receive",String.class,"FT101_FLASH_BUSY");check(!(Boolean)get(service,"connected")&&((String)get(service,"warning")).contains("busy flashing"),"firmware ownership blocks Walk and remains visible");
  SystemClock.now=0;set(service,"warning",get(service,"GPS_PENDING"));service.onLocationChanged(new android.location.Location(null));check(((String)get(service,"warning")).isEmpty(),"fresh GPS clears only the missing-fix warning");
  set(service,"warning","Radio busy");service.onLocationChanged(new android.location.Location(null));check(get(service,"warning").equals("Radio busy"),"GPS recovery does not hide a radio failure");
  retryChecks();sfSwitchChecks();
  System.out.println("Production service checks passed: AP poll exclusion, packet retry bounds, acceptance guard, single measurement, cancellation, rejection details, persistence and capability gate.");
 }
 private static void sfSwitchChecks()throws Exception{
  TestService service=new TestService();StringWriter commands=new StringWriter();set(service,"radio",new BufferedWriter(commands));set(service,"json",new BufferedWriter(new StringWriter()));set(service,"csv",new BufferedWriter(new StringWriter()));set(service,"raw",new BufferedWriter(new StringWriter()));set(service,"wake",new android.os.PowerManager.WakeLock());set(service,"connected",true);set(service,"running",true);set(service,"andreas",true);set(service,"sf",12);set(service,"sfMode","sweep");set(service,"sfTest",new SfTest("123456",true,42,SfPacket.SWEEP,10,869525000));
  SfTest.Update update=new SfTest.Update();update.radioSf=7;call(service,"sfUpdate",SfTest.Update.class,update);check((Integer)get(service,"sfSwitchStage")==1&&commands.toString().trim().endsWith("AP+STOP"),"SF change first waits for radio Stop");
  int sent=commands.getBuffer().length();long stopAttempt=(Long)get(service,"sfStopAttempt");
  call(service,"receive",String.class,"+AP:ERROR");call(service,"receive",String.class,"+AP:ERROR");
  check((Boolean)get(service,"running")&&commands.getBuffer().length()==sent,"a rejected SF Stop schedules one retry without ending the run");
  call(service,"retrySfStop",long.class,stopAttempt);int tried=commands.getBuffer().length();
  call(service,"retrySfStop",long.class,stopAttempt);
  check(tried>sent&&tried==commands.getBuffer().length()&&(Integer)get(service,"sf")==12,"SF Stop retries once and a retry alone cannot commit SF");
  call(service,"receive",String.class,"+AP:STOPPED");check((Boolean)get(service,"running")&&get(service,"json")!=null&&(Integer)get(service,"sfSwitchStage")==2,"SF Stop does not close the live test or logs");check(commands.toString().contains("AP+START=5,"),"SF change sends the target DR");
  call(service,"receive",String.class,"+AP:READY");check((Integer)get(service,"sf")==7&&(Integer)get(service,"sfSwitchStage")==0,"only READY commits the new SF");
  update.radioSf=8;call(service,"sfUpdate",SfTest.Update.class,update);
  call(service,"receive",String.class,"+AP:ERROR");long accepted=(Long)get(service,"sfStopAttempt");
  call(service,"receive",String.class,"+AP:QUEUED");int queued=commands.getBuffer().length();
  call(service,"retrySfStop",long.class,accepted);
  check(commands.getBuffer().length()==queued,"a queued SF Stop cancels its deferred retry");
  call(service,"receive",String.class,"+AP:STOPPED");call(service,"receive",String.class,"+AP:READY");
  check((Integer)get(service,"sf")==8,"late original acceptance still completes the retune");
  update.radioSf=9;call(service,"sfUpdate",SfTest.Update.class,update);
  call(service,"receive",String.class,"+AP:ERROR");call(service,"retrySfStop",long.class,(Long)get(service,"sfStopAttempt"));
  call(service,"receive",String.class,"+AP:ERROR");
  check(!(Boolean)get(service,"running")&&((String)get(service,"warning")).contains("rejected the SF change"),"a second SF Stop rejection stops and saves visibly");
  int cleanup=commands.getBuffer().length();call(service,"receive",String.class,"+AP:ERROR");check(commands.getBuffer().length()==cleanup,"cleanup rejection cannot loop Stop commands");
  call(service,"receive",String.class,"+AP:STOPPED");check(get(service,"json")==null,"failed retune closes logs after cleanup");
  set(service,"json",new BufferedWriter(new StringWriter()));set(service,"csv",new BufferedWriter(new StringWriter()));set(service,"raw",new BufferedWriter(new StringWriter()));set(service,"sfTest",new SfTest("123456",true,43,SfPacket.SWEEP,10,869525000));
  set(service,"running",false);set(service,"starting",true);set(service,"awaitingStart",true);set(service,"sfInitialStop",1);set(service,"pendingCommand",RawRadio.start(12,7,869525000));commands.getBuffer().setLength(0);
  call(service,"receive",String.class,"OK");check((Integer)get(service,"sfInitialStop")==2&&commands.toString().trim().equals("AP+STOP"),"initial vendor Stop confirmation precedes raw Stop");
  call(service,"receive",String.class,"+AP:STOPPED");check((Integer)get(service,"sfInitialStop")==0&&commands.toString().contains("AP+START=0,7,869525000"),"initial raw Stop starts the SF12 rendezvous without closing logs");
  check(get(service,"json")!=null&&!(Boolean)get(service,"running"),"initial Stop cannot finish or start the session");call(service,"receive",String.class,"+AP:READY");check((Boolean)get(service,"running"),"rendezvous starts only on READY");
  SystemClock.now=10000;set(service,"sfSwitchStage",1);set(service,"sfSwitchAt",0L);call(service,"customTick");check(!(Boolean)get(service,"running")&&((String)get(service,"warning")).contains("SF change"),"missing switch acknowledgement stops visibly");call(service,"receive",String.class,"+AP:STOPPED");check(get(service,"json")==null,"user/failed Stop closes SF logs");
 }
 private static TestService packetService(StringWriter commands,StringWriter rows,StringWriter trace,long session)throws Exception{
  TestService service=new TestService();set(service,"radio",new BufferedWriter(commands));set(service,"json",new BufferedWriter(rows));set(service,"csv",new BufferedWriter(new StringWriter()));set(service,"raw",new BufferedWriter(new StringWriter()));set(service,"diagnostics",new BufferedWriter(trace));set(service,"wake",new android.os.PowerManager.WakeLock());set(service,"connected",true);set(service,"andreas",true);set(service,"kit","123456");set(service,"role",1);
  AndreasTest custom=new AndreasTest("123456",true,session,10,3000);set(service,"custom",custom);set(service,"awaitingStart",true);call(service,"receive",String.class,"+AP:READY");call(service,"customUpdate",AndreasTest.Update.class,custom.tick(SystemClock.now,FIX));return service;
 }
 private static int sends(StringWriter commands){int count=0;for(String line:commands.toString().split("\\r?\\n"))if(line.startsWith("AP+SEND="))count++;return count;}
 private static void retryChecks()throws Exception{
  SystemClock.now=0;StringWriter commands=new StringWriter(),rows=new StringWriter(),trace=new StringWriter();TestService service=packetService(commands,rows,trace,42);byte[] packet=((byte[])get(service,"customTx")).clone();String initial=commands.toString();
  call(service,"receive",String.class,"+AP:ERROR");long attempt=(Long)get(service,"packetAttempt");check((Boolean)get(service,"running")&&(Boolean)get(service,"packetRetryPending"),"an unaccepted rejected packet gets one pending retry");check(sends(commands)==1,"scheduling a retry does not immediately duplicate the command");call(service,"receive",String.class,"ERROR");check((Boolean)get(service,"running")&&sends(commands)==1,"multiple fragment rejections before the retry do not create extra attempts");
  call(service,"receive",String.class,"+AP:REJECT,LENGTH,97");check(((String)get(service,"warning")).contains("LENGTH,97")&&(Boolean)get(service,"running"),"framing rejection remains visible during retry");
  SystemClock.now=100;call(service,"retryPacket",long.class,attempt);check(sends(commands)==2&&commands.toString().equals(initial+initial),"retry preserves every payload byte");check((Integer)get(service,"radioRetries")==1,"one actual retry is counted");
  call(service,"receive",String.class,"+AP:QUEUED");call(service,"receive",String.class,"+AP:TX,OK");check(((String)get(service,"warning")).isEmpty(),"successful retry clears its transient rejection warning");check(trace.toString().contains("packet_retry_accepted"),"recovery remains recorded in diagnostics");check(!((JSONObject)get(service,"current")).optString("txReplyConfirmed","").equals("true"),"accepted retry and local TX cannot prove peer delivery");
  LocationExchange peer=new LocationExchange("123456",false,1,10,3000);byte[] reply=peer.receive(packet,300,FIX,new LocationExchange.Signal(-95,5)).response;String rx="+AP:RX,44,-96,6,"+RawRadio.send(reply).substring(8);SystemClock.now=300;call(service,"receive",String.class,rx);call(service,"receive",String.class,rx);
  check(rows.toString().trim().split("\\n").length==1&&rows.toString().contains("\"radioCommandRetries\":1"),"retry and duplicate reply retain a single completed measurement with retry metadata");
  SystemClock.now=10000;commands=new StringWriter();service=packetService(commands,new StringWriter(),new StringWriter(),99);call(service,"receive",String.class,"+AP:ERROR");attempt=(Long)get(service,"packetAttempt");call(service,"receive",String.class,"+AP:QUEUED");call(service,"retryPacket",long.class,attempt);check(sends(commands)==1&&(Integer)get(service,"radioRetries")==0,"late acceptance cancels the pending retry without duplicate transmission");
  SystemClock.now=20000;commands=new StringWriter();service=packetService(commands,new StringWriter(),new StringWriter(),101);call(service,"receive",String.class,"+AP:QUEUED");call(service,"receive",String.class,"+AP:ERROR");check(!(Boolean)get(service,"running")&&sends(commands)==1,"an already accepted packet is never resent after a rejection");
  SystemClock.now=30000;commands=new StringWriter();service=packetService(commands,new StringWriter(),new StringWriter(),103);call(service,"receive",String.class,"ERROR");attempt=(Long)get(service,"packetAttempt");call(service,"retryPacket",long.class,attempt);call(service,"receive",String.class,"+AP:ERROR");call(service,"retryPacket",long.class,attempt);check(!(Boolean)get(service,"running")&&sends(commands)==2&&(Integer)get(service,"radioRejects")==2,"a second rejection stops and saves without a third attempt");
  SystemClock.now=40000;commands=new StringWriter();service=packetService(commands,new StringWriter(),new StringWriter(),105);call(service,"receive",String.class,"+AP:ERROR");attempt=(Long)get(service,"packetAttempt");call(service,"receive",String.class,"+AP:REJECT,NOT_RUNNING");call(service,"retryPacket",long.class,attempt);check(!(Boolean)get(service,"running")&&sends(commands)==1,"a stopped radio cannot be hidden by retries");
  SystemClock.now=50000;commands=new StringWriter();service=packetService(commands,new StringWriter(),new StringWriter(),107);call(service,"receive",String.class,"+AP:ERROR");attempt=(Long)get(service,"packetAttempt");call(service,"stopTest");call(service,"retryPacket",long.class,attempt);check(sends(commands)==1,"Stop cancels a pending retry before it can transmit");
  SystemClock.now=60000;commands=new StringWriter();service=packetService(commands,new StringWriter(),new StringWriter(),109);call(service,"receive",String.class,"+AP:ERROR");attempt=(Long)get(service,"packetAttempt");call(service,"retryPacket",long.class,attempt);call(service,"warn",String.class,"GPS permission was revoked");call(service,"receive",String.class,"+AP:QUEUED");check(get(service,"warning").equals("GPS permission was revoked"),"retry recovery preserves unrelated warnings");
 }
}
