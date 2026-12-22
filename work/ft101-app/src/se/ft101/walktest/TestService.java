package se.ft101.walktest;
import android.app.*;import android.content.*;import android.location.*;import android.os.*;
import org.json.*;import java.io.*;import java.text.SimpleDateFormat;import java.util.*;import java.util.concurrent.*;

public class TestService extends Service implements LocationListener {
 public static volatile TestService live;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();private final Handler handler=new Handler(Looper.getMainLooper());
 private java.lang.Process broker;private BufferedWriter radio,csv,json,raw,diagnostics;private long diagnosticsUntil=Long.MAX_VALUE;private LocationManager lm;private PowerManager.WakeLock wake;
 private final LinkHealth link=new LinkHealth();
 private BufferedWriter runEvents;
 private String stopCause="";
 private boolean probeOnLoss;
 private volatile boolean connected,radioReady,running,closing,awaitingStart,awaitingStop,starting;
 private volatile String message="Ready",file="",warning="";private String packetRetryWarning="";private long warningId=System.currentTimeMillis();private volatile Location fix;
 private static final String GPS_PENDING="GPS unavailable: radio readings will be saved without coordinates.";
 private int role=0,interval=10,epoch=0,sf=7,power=0;private long frequency=867100000,lastRadio=0,startRequested=0;
 private String kit="",deviceId="",pendingCommand="",lastCommand="",rejectedCommand="";private Intent requested;
 private boolean andreas,rawCapable,finishing;private long rawCapabilityAt,startAttempt,stopAttempt;
 private SfTest sfTest;private String sfMode="fixed";private int sfStep=10,sfTarget=12,sfSwitchStage,sfInitialStop;private long sfSwitchAt,sfStopAttempt;private int sfStopRetry;private boolean sfStopQueued;private String sfWarning="";
 private AndreasTest custom;private byte[] customTx;private JSONObject customTxRow;private boolean packetQueued,packetRetryPending,packetRetrySent;private int packetRetries,radioRetries,radioRejects;private long packetAttempt;private final Map<String,JSONObject> customPositions=new HashMap<>();
 private Protocol.Stats previous,latest;private PacketWindows windows;private final Map<Long,JSONObject> positions=new HashMap<>();
 private WalkHistory points=new WalkHistory();private JSONObject current=new JSONObject();private double distance=0;private Location distanceFix;
 public IBinder onBind(Intent i){return null;}
 public void onCreate(){super.onCreate();live=this;SharedPreferences p=getSharedPreferences("walk",MODE_PRIVATE);deviceId=p.getString("deviceId","");if(deviceId.isEmpty()){deviceId=UUID.randomUUID().toString().substring(0,8);p.edit().putString("deviceId",deviceId).apply();}
  getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("test","Walk test",NotificationManager.IMPORTANCE_LOW));
  Intent i=new Intent(this,MainActivity.class);startForeground(1,new Notification.Builder(this,"test").setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("FT101 LoRa Pro").setContentText("GPS and PingPong test").setContentIntent(PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).setOngoing(true).build());
  lm=(LocationManager)getSystemService(LOCATION_SERVICE);wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"FT101LoRaPro:Test");handler.post(tick);
 }
 public int onStartCommand(Intent i,int flags,int id){if(i==null){stopSelf();return START_NOT_STICKY;}String a=i.getAction();
  if("start".equals(a))worker.execute(()->requestStart(i));else if("connect".equals(a)){gps();worker.execute(()->connect());}else if("stop".equals(a))worker.execute(()->stopBecause("Stopped on this phone"));else if("disconnect".equals(a))worker.execute(()->{stopBecause("Radio disconnected on this phone");disconnect();handler.post(()->stopSelf());});return START_NOT_STICKY;
 }
 private synchronized void warn(String text){warning=text;warningId++;message=text;}
 private synchronized void warnPacketRetry(String text){packetRetryWarning=text;warn(text);}
 private synchronized void recoveredPacketRetry(){if(warning.equals(packetRetryWarning)){warning="";message="Packet retry accepted - test running";}packetRetryWarning="";}
 public int refreshMillis(){return running&&interval<=2?250:1000;}
 private void gps(){handler.post(()->{try{lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000,0,this);Location l=lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);if(l!=null)fix=l;}catch(SecurityException e){warn("Precise location permission is required to start the test.");}});}
 private void connect(){if(connected)return;closing=false;message="Connecting radio";
  try{if(broker!=null){try{broker.destroy();}catch(Exception ignored){}broker=null;}closing=false;File powerFile=new File(getFilesDir(),"radio-power");try(InputStream in=getAssets().open("radio-power");OutputStream out=new FileOutputStream(powerFile)){byte[] b=new byte[4096];int n;while((n=in.read(b))>0)out.write(b,0,n);}powerFile.setExecutable(true,false);
   String script="exec 9>/data/local/tmp/ft101-radio.lock || exit 4; flock -n 0 <&9 || { echo FT101_FLASH_BUSY; exit 9; }; am force-stop com.fieldtesterapp; '"+powerFile.getAbsolutePath()+"' || exit 5; saved=$(stty -F /dev/ttysWK1 -g) || exit 6; stty -F /dev/ttysWK1 115200 raw -echo -ixon -ixoff -crtscts clocal cread || exit 6; exec 3<>/dev/ttysWK1 || exit 4; cat <&3 3<&- 9>&- & child=$!; trap 'kill $child 2>/dev/null; wait $child 2>/dev/null; stty -F /dev/ttysWK1 \"$saved\"' EXIT; trap 'exit 0' HUP INT TERM; while IFS= read -r line; do printf '%s\\r\\n' \"$line\" >&3; case \"$line\" in AP+*) sleep 0.05 || exit 7;; esac; done";
   broker=new ProcessBuilder("su","-c",script).start();final java.lang.Process session=broker;radio=new BufferedWriter(new OutputStreamWriter(session.getOutputStream(),"UTF-8"));connected=true;radioReady=false;rawCapable=false;rawCapabilityAt=0;
   new Thread(()->{try(BufferedReader r=new BufferedReader(new InputStreamReader(session.getInputStream(),"UTF-8"))){String s;while((s=r.readLine())!=null){final String line=s.trim();worker.execute(()->{if(session==broker)receive(line);});}}catch(Exception ignored){}try{worker.execute(()->{if(session==broker&&!closing){connected=false;radioReady=false;starting=false;warn("Radio disconnected. The test was stopped and saved.");finishBecause("Radio disconnected unexpectedly");}});}catch(RejectedExecutionException ignored){}},"radio-reader").start();
   new Thread(()->{try(BufferedReader r=new BufferedReader(new InputStreamReader(session.getErrorStream()))){String s;while((s=r.readLine())!=null)if(s.contains("denied")||s.contains("not found"))warn("Radio/root: "+s);}catch(Exception ignored){}},"radio-error").start();send("AT");handler.postDelayed(poll,1000);
  }catch(Exception e){starting=false;warn("Connection failed: "+e.getMessage());disconnect();}
 }
 private void pollRadio()throws IOException{if(!connected||closing||awaitingStart||awaitingStop)return;if(andreas&&(running||customTx!=null))return;send(andreas?"AP+CAP?":"AT+PINGPONG?");}
 private final Runnable poll=new Runnable(){public void run(){if(connected&&!closing){worker.execute(()->{try{pollRadio();}catch(Exception e){warn("Radio read failed: "+e.getMessage());}});handler.postDelayed(this,running?Protocol.pollMillis(interval):1000);}}};
 private final Runnable tick=new Runnable(){public void run(){if(!closing){worker.execute(()->{tryStart();if(running)checkLink();if(running&&andreas&&(custom!=null||sfTest!=null))customTick();if(running&&windows!=null)publish(windows.advance(System.currentTimeMillis(),SystemClock.elapsedRealtime()-lastRadio<=10000));});handler.postDelayed(this,running&&interval<=2?250:1000);}}};
 private void send(String s)throws IOException{if(radio==null)throw new IOException("Radio is disconnected");radio.write(s);radio.newLine();radio.flush();lastCommand=s.startsWith("AP+SEND=")?"AP+SEND":s;traceRadio("tx",s);}
 private void closeDiagnostics(){
  try{if(diagnostics!=null)diagnostics.close();}catch(IOException ignored){}
  diagnostics=null;
 }
 private void traceRadio(String direction,String line){if(diagnostics==null)return;
  if(SystemClock.elapsedRealtime()>=diagnosticsUntil){closeDiagnostics();return;}
  if(!running&&!starting&&!awaitingStart&&!awaitingStop
   &&(("tx".equals(direction)&&"AP+CAP?".equals(line))||("rx".equals(direction)&&RawRadio.capable(line))))return;
  try{JSONObject event=new JSONObject();event.put("time",System.currentTimeMillis());event.put("elapsed",SystemClock.elapsedRealtime());event.put("direction",direction);event.put("line",line);event.put("bytes",line.getBytes("UTF-8").length+("tx".equals(direction)?2:0));diagnostics.write(event.toString());diagnostics.newLine();diagnostics.flush();}catch(Exception e){if(warning.isEmpty())warn("Radio diagnostics could not be saved: "+e.getMessage());}}
 private void requestStart(Intent i){if(running||starting||awaitingStop){warn("Stop the current test before starting another test.");return;}
  boolean customMode="andreas".equals(i.getStringExtra("protocolMode"));
  if(i.getStringExtra("protocolMode")!=null&&!customMode&&!"milesight".equals(i.getStringExtra("protocolMode"))){warn("Select a supported protocol.");return;}
  try{Protocol.start(i.getStringExtra("kit"),i.getIntExtra("role",0),i.getIntExtra("sf",7),i.getIntExtra("power",0),i.getLongExtra("frequency",867100000),0,0,i.getIntExtra("interval",10));}catch(Exception e){warn(e.getMessage());return;}
  String testMode=i.getStringExtra("sfMode");if(testMode==null)testMode="fixed";
  if(!Arrays.asList("fixed","sweep","adaptive").contains(testMode)||!customMode&&!testMode.equals("fixed")){warn("SF Sweep and Adaptive SF require Andreas Mode on both phones.");return;}
  int step=i.getIntExtra("sfStep",10);if(!testMode.equals("fixed")&&(step<10||step>120)){warn("SF step must be a whole number from 10 to 120 seconds.");return;}
  sfMode=testMode;sfStep=step;sfSwitchStage=0;sfWarning="";warning="";andreas=customMode;rawCapable=false;rawCapabilityAt=0;radioRetries=0;radioRejects=0;requested=new Intent(i);starting=true;startRequested=SystemClock.elapsedRealtime();gps();connect();tryStart();
 }
 private synchronized void tryStart(){if(!starting||awaitingStart||requested==null)return;if(SystemClock.elapsedRealtime()-startRequested>90000){starting=false;warn("Start timed out after 90 seconds. Check the radio connection and obtain a fresh GPS fix.");return;}
  if(!radioReady){message="Connecting radio";return;}
  if(andreas&&!rawCapable){if(rawCapabilityAt==0){try{send("AP+CAP?");rawCapabilityAt=SystemClock.elapsedRealtime();}catch(Exception e){starting=false;warn("Could not check Andreas radio firmware.");}}else if(SystemClock.elapsedRealtime()-rawCapabilityAt>5000){warn("Andreas radio firmware was not detected. Select Milesight mode or flash Andreas firmware.");disconnect();}return;}
  Location l=fix;if(!andreas&&(l==null||age(l)>10)){message="Waiting for a fresh GPS fix…";return;}
  if(andreas&&(l==null||age(l)>10))warn(GPS_PENDING);
  try{kit=requested.getStringExtra("kit");role=requested.getIntExtra("role",0);sf=requested.getIntExtra("sf",7);power=requested.getIntExtra("power",0);frequency=requested.getLongExtra("frequency",867100000);interval=requested.getIntExtra("interval",10);
   if(!sfMode.equals("fixed")){sf=12;interval=sfStep;}
   probeOnLoss=role==1&&!sfMode.equals("fixed")&&"probe".equals(requested.getStringExtra("linkLoss"));
   pendingCommand=andreas?RawRadio.start(sf,power,frequency):Protocol.start(kit,role,sf,power,frequency,l.getLongitude(),l.getLatitude(),interval);file="walk-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date())+"-"+(SystemClock.elapsedRealtime()%1000)+".csv";
   csv=writer(file);json=writer(file.replace(".csv",".jsonl"));raw=writer(file.replace(".csv",".raw.jsonl"));closeDiagnostics();diagnostics=andreas?writer(file.replace(".csv",".radio.jsonl")):null;diagnosticsUntil=Long.MAX_VALUE;lastCommand="";rejectedCommand="";
   if(!andreas)csv.write("time_utc,epoch_ms,role,device_id,kit_id,interval_s,window_id,counter_epoch,gps_lat,gps_lon,gps_accuracy_m,gps_age_s,gps_fresh,rx_received,tx_reply_confirmed,rx_percent_this_interval,tx_reply_percent_this_interval,measured_intervals,up_sent_total,up_ok_total,down_sent_total,down_ok_total,master_rssi_mean_dbm,slave_rssi_mean_dbm,frequency_hz,sf,tx_power_dbm,rx_rssi_mean_dbm,tx_reply_rssi_mean_dbm,rx_snr_mean_db,tx_reply_snr_mean_db,rx_signal_poll_ms,tx_signal_poll_ms,protocol_mode,signal_source\n");
   else csv.write("time_utc,epoch_ms,role,device_id,kit_id,packet_id,gps_lat,gps_lon,gps_accuracy_m,gps_fresh,peer_lat,peer_lon,peer_accuracy_m,peer_utc_s,rx_received,tx_reply_confirmed,rx_rssi_dbm,rx_snr_db,peer_rx_rssi_dbm,peer_rx_snr_db,frequency_hz,sf,power_index,protocol_mode,signal_source,radio_command_retries,sf_mode,sweep_number,tx_sent,sf_step_s\n");
   csv.flush();stopCause="";try{runEvents=writer(file.replace(".csv",".events.jsonl"));}catch(IOException e){runEvents=null;warn("Could not open the test event log.");}event("starting",null);customPositions.clear();rawCapabilityAt=0;sfTest=andreas&&!sfMode.equals("fixed")?new SfTest(kit,role==1,Integer.toUnsignedLong(new java.security.SecureRandom().nextInt())|1,sfMode.equals("sweep")?SfPacket.SWEEP:SfPacket.ADAPTIVE,sfStep,frequency):null;custom=andreas&&sfTest==null?new AndreasTest(kit,role==1,Integer.toUnsignedLong(new java.security.SecureRandom().nextInt())|1,interval,Math.max(100,Math.min(interval*1000-250,sf>=11?7000:sf==10?5000:3000))):null;points=new WalkHistory();positions.clear();current=new JSONObject();previous=null;latest=null;windows=null;epoch=0;distance=0;distanceFix=null;awaitingStart=true;message="Starting test…";sfInitialStop=sfTest!=null?1:0;send(sfInitialStop==1?"AT+PINGPONG=0":pendingCommand);
   final long attempt=++startAttempt;
   handler.postDelayed(()->worker.execute(()->{if(awaitingStart&&attempt==startAttempt){awaitingStart=false;starting=false;warn("The radio did not confirm Start. Check the settings and radio connection.");try{send(andreas?"AP+STOP":"AT+PINGPONG=0");}catch(Exception ignored){}finishBecause("Radio did not confirm Start");}}),8000);
  }catch(Exception e){starting=false;awaitingStart=false;warn("Start failed: "+e.getMessage());finishBecause("Start failed");}
 }
 private BufferedWriter writer(String name)throws IOException{return new BufferedWriter(new OutputStreamWriter(new FileOutputStream(new File(getFilesDir(),name)),"UTF-8"));}
 private void receive(String line){if(line.isEmpty())return;traceRadio("rx",line);
  if(line.equals("FT101_FLASH_BUSY")){awaitingStart=false;starting=false;warn("Radio is busy flashing. Wait until the flasher finishes.");disconnect();return;}
  if(andreas&&starting&&!rawCapable&&rawCapabilityAt>0&&(line.equals("ERROR")||line.startsWith("+AP:ERROR"))){warn("Andreas radio firmware was not detected. Select Milesight mode or flash Andreas firmware.");disconnect();return;}
  if(RawRadio.capable(line)){rawCapable=true;radioReady=true;lastRadio=SystemClock.elapsedRealtime();tryStart();return;}
  if(andreas&&line.startsWith("+AP:")){customReceive(line);return;}
  if(andreas&&running&&line.equals("ERROR")){customReceive(line);return;}
  if(line.equals("OK")){lastRadio=SystemClock.elapsedRealtime();radioReady=true;if(sfInitialStop==1&&awaitingStart){sfInitialStop=2;try{send("AP+STOP");}catch(Exception e){warn("Could not stop the previous radio mode.");finishBecause("Could not stop the previous radio mode");}return;}if(!andreas&&awaitingStart){awaitingStart=false;starting=false;running=true;message="Waiting for peer…";beginLink();if(!wake.isHeld())wake.acquire();}else if(!andreas&&awaitingStop){awaitingStop=false;message="Stopped · saved";finish();}else if(!running&&!starting&&!awaitingStop)message="Radio connected";tryStart();return;}
  if(line.contains("ERROR")||line.contains("FAIL")){warn("The radio rejected the command: "+line+". Check kit ID, frequency, spreading factor, power and interval.");awaitingStart=false;starting=false;if(!running)finishBecause("Radio rejected a command");return;}
  if(andreas)return;
  Protocol.Stats s=Protocol.parse(line);if(s==null){String state=line.replaceFirst("^\\+?PINGPONG\\s*:\\s*","");if(state.matches("[1-4]")){lastRadio=SystemClock.elapsedRealtime();radioReady=true;if(running&&(state.equals("1")||state.equals("4"))){warn(state.equals("1")?"Pairing failed. Both phones need the same kit ID, frequency and spreading factor, with opposite roles.":"The radio stopped the test.");finishBecause(state.equals("1")?"Pairing failed":"Radio stopped the test");}}tryStart();return;}
  lastRadio=SystemClock.elapsedRealtime();radioReady=true;latest=s;if(!running){tryStart();return;}
  try{long now=System.currentTimeMillis();JSONObject j=s.json();j.put("time",now);j.put("role",role);addGps(j,fix);raw.write(j.toString());raw.newLine();raw.flush();
   if(previous!=null&&(s.upSent<previous.upSent||s.upOk<previous.upOk||s.downSent<previous.downSent||s.downOk<previous.downOk))epoch++;
   if(s.state==3){long rx=role==1?s.downOk:s.upOk,tx=role==1?s.upSent:s.downSent,reply=role==1?s.upOk:s.downOk;
    long prior=previous==null?0:(role==1?previous.downOk:previous.upOk);
    if(rx>prior)peerSeen();
    if(windows==null){windows=new PacketWindows(interval,role==1);windows.begin(now,rx,tx,reply,epoch);capture(windows.active());}else publish(windows.observe(now,rx,tx,reply,epoch));updateActive();
    message="Paired · test running";
   }else if(s.state==2)message="Waiting for peer…";else if(s.state==1||s.state==4){warn(s.state==1?"Pairing failed. Both phones need the same kit ID, frequency and spreading factor, with opposite roles.":"The radio stopped the test.");finishBecause(s.state==1?"Pairing failed":"Radio stopped the test");}
   previous=s;
  }catch(Exception e){warn("Log failed: "+e.getMessage());}
 }
 private LocationExchange.Fix customFix(){Location l=fix;long utc=System.currentTimeMillis()/1000;return l!=null&&age(l)<=10?new LocationExchange.Fix(l.getLatitude(),l.getLongitude(),l.getAccuracy(),utc,true):LocationExchange.Fix.unknown(utc);}
 private void customTick(){try{if(sfTest!=null){if(sfSwitchStage!=0&&SystemClock.elapsedRealtime()-sfSwitchAt>5000){warn("Radio did not confirm the SF change. Test stopped and saved.");stopBecause("Radio did not confirm the SF change");return;}sfUpdate(sfTest.tick(System.currentTimeMillis(),customFix(),sfSwitchStage==0?sf:-1,probeOnLoss&&link.lost()));if(sfTest!=null&&warning.isEmpty())message=sfTest.status(System.currentTimeMillis());return;}customUpdate(custom.tick(SystemClock.elapsedRealtime(),customFix()));}catch(Exception e){warn("Andreas scheduling failed: "+e.getMessage());try{send("AP+STOP");}catch(Exception ignored){}finishBecause("Andreas scheduling failed");}}
 private void customReceive(String line){
  lastRadio=SystemClock.elapsedRealtime();
  if("+AP:STOPPED".equals(line)&&sfInitialStop==2&&awaitingStart){sfInitialStop=0;try{send(pendingCommand);}catch(Exception e){warn("Could not start the SF test.");finishBecause("Could not start the SF test");}return;}
  if("+AP:QUEUED".equals(line)&&running&&customTx!=null&&!awaitingStop){boolean recovering=packetRetryPending||packetRetrySent;packetQueued=true;packetRetryPending=false;if(recovering){traceRadio("state",packetRetrySent?"packet_retry_accepted":"packet_original_accepted");recoveredPacketRetry();}return;}
  if("+AP:QUEUED".equals(line)&&sfSwitchStage==1&&running){sfStopQueued=true;return;}
  if("+AP:STOPPED".equals(line)&&sfSwitchStage==1&&running&&!awaitingStop){try{sfSwitchStage=2;sfSwitchAt=SystemClock.elapsedRealtime();send(RawRadio.start(sfTarget,power,frequency));}catch(Exception e){warn("SF change failed: "+e.getMessage());finishBecause("SF change failed");}return;}
  if("+AP:READY".equals(line)&&sfSwitchStage==2&&running){sf=sfTarget;sfSwitchStage=0;traceRadio("state","sf_ready_"+sf);return;}
  if("+AP:READY".equals(line)&&awaitingStart&&(custom!=null||sfTest!=null)){awaitingStart=false;starting=false;running=true;message="Waiting for peer...";if(sfTest!=null)sfTest.ready();else custom.ready(SystemClock.elapsedRealtime());beginLink();if(!wake.isHeld())wake.acquire();return;}
  if("+AP:STOPPED".equals(line)){awaitingStop=false;if(running||starting){message="Radio stopped test";finishBecause("Radio stopped the test");}else{message="Stopped - saved";finish();}return;}
  if(line.startsWith("+AP:REJECT,")){String reason=line.substring(11);if(packetRetryPending&&!reason.equals("NOT_RUNNING")){warnPacketRetry("Radio rejected packet command ("+reason+"). Retrying once.");return;}if(packetRetryPending){rejectPacket(reason);return;}warn("Andreas radio rejected the command: "+reason+"\nLast sent: "+rejectedCommand);return;}
  if(line.startsWith("+AP:ERROR")||line.equals("ERROR")||"+AP:BUSY".equals(line)){rejectedCommand=lastCommand;
   if(sfSwitchStage==1&&running&&!sfStopQueued&&(line.equals("+AP:ERROR")||line.equals("ERROR"))){
    if(sfStopRetry==0){
     sfStopRetry=1;traceRadio("state","sf_stop_retry_scheduled");
     final long attempt=sfStopAttempt;handler.postDelayed(()->worker.execute(()->retrySfStop(attempt)),150);
     return;
    }
    if(sfStopRetry==1)return;
   }
   if(sfSwitchStage!=0&&running){failSfSwitch(line);return;}
   // Stop timeout handles a rejected cleanup, and an idle reply must not trigger another Stop.
   if(awaitingStop||(!running&&!starting&&!awaitingStart))return;
   if((line.equals("+AP:ERROR")||line.equals("ERROR"))&&running&&customTx!=null&&!packetQueued&&packetRetryPending&&"AP+SEND".equals(lastCommand)){traceRadio("state","packet_initial_reject_repeat");warnPacketRetry("Radio rejected a packet command. Retrying once.");return;}if("AP+SEND".equals(lastCommand))radioRejects++;if((line.equals("+AP:ERROR")||line.equals("ERROR"))&&running&&customTx!=null&&!packetQueued&&!packetRetryPending&&packetRetries==0&&"AP+SEND".equals(lastCommand)){packetRetries=1;packetRetryPending=true;traceRadio("state","packet_retry_scheduled");warnPacketRetry("Radio rejected a packet command. Retrying once.");final long attempt=packetAttempt;handler.postDelayed(()->worker.execute(()->retryPacket(attempt)),100);return;}rejectPacket(line);return;}
  if("+AP:TX,FAIL".equals(line)||"+AP:TX,OK".equals(line)){try{if(raw!=null){JSONObject event=new JSONObject();event.put("time",System.currentTimeMillis());event.put("protocolMode","andreas");event.put("event","hardware_tx");event.put("ok","+AP:TX,OK".equals(line));event.put("packet",customTx==null?JSONObject.NULL:RawRadio.send(customTx).substring(8));raw.write(event.toString());raw.newLine();raw.flush();}customTx=null;}catch(Exception e){message="Packet log failed: "+e.getMessage();}if("+AP:TX,FAIL".equals(line))message="Radio TX timeout";return;}
  if(!running||custom==null&&sfTest==null)return;
  RawRadio.Reception r=RawRadio.receive(line);if(r==null)return;
  if(sfTest!=null){if(!SfPacket.isFrame(r.packet)){if(sfWarning.isEmpty()){sfWarning="Peer is using Fixed SF. Select the same SF test on both phones.";warn(sfWarning);}return;}try{SfTest.Update update=sfTest.receive(r.packet,System.currentTimeMillis(),customFix(),r.signal,sfSwitchStage==0?sf:-1);if(update.accepted)peerSeen();if(!update.warning.isEmpty()&&!update.warning.equals(sfWarning)){sfWarning=update.warning;warn(sfWarning);}JSONObject event=new JSONObject();event.put("time",System.currentTimeMillis());event.put("protocolMode","andreas");event.put("packet",RawRadio.send(r.packet).substring(8));event.put("accepted",update.accepted);event.put("sf",sf);event.put("rssi",r.signal.rssi);event.put("snr",r.signal.snr);raw.write(event.toString());raw.newLine();raw.flush();sfUpdate(update);}catch(Exception e){warn("SF packet failed: "+e.getMessage());stopBecause("SF packet processing failed");}return;}
  if(SfPacket.isFrame(r.packet)){if(sfWarning.isEmpty()){sfWarning="Peer is using an SF test. Select the same SF test on both phones.";warn(sfWarning);}return;}
  try{AndreasTest.Update update=custom.receive(r.packet,SystemClock.elapsedRealtime(),customFix(),r.signal);if(update.accepted)peerSeen();JSONObject event=new JSONObject();event.put("time",System.currentTimeMillis());event.put("protocolMode","andreas");event.put("packet",RawRadio.send(r.packet).substring(8));event.put("accepted",update.accepted);event.put("rssi",r.signal.rssi);event.put("snr",r.signal.snr);addGps(event,fix);raw.write(event.toString());raw.newLine();raw.flush();customUpdate(update);if(update.accepted&&running)message="Paired - test running";}catch(Exception e){message="Packet log failed: "+e.getMessage();}
 }
 private void retrySfStop(long attempt){
  if(!running||sfSwitchStage!=1||sfStopQueued||sfStopRetry!=1||attempt!=sfStopAttempt)return;
  sfStopRetry=2;traceRadio("state","sf_stop_retry_sent");
  try{send("AP+STOP");}catch(IOException e){failSfSwitch(e.getMessage());}
 }
 private void failSfSwitch(String reason){
  warn("Radio rejected the SF change ("+reason+"). Test stopped and saved.");
  stopBecause("Radio rejected the SF change ("+reason+")");
 }
 private synchronized void retryPacket(long attempt){if(!running||customTx==null||packetAttempt!=attempt||packetQueued||!packetRetryPending)return;packetRetryPending=false;try{packetRetrySent=true;radioRetries++;if(customTxRow!=null)customTxRow.put("radioCommandRetries",packetRetries);traceRadio("state","packet_retry_sent");send(RawRadio.send(customTx));}catch(Exception e){rejectPacket("Packet retry failed: "+e.getMessage());}}
 private void rejectPacket(String reason){packetRetryPending=false;packetAttempt++;traceRadio("state","packet_rejected_terminal");warn("Andreas radio rejected the command: "+reason+"\nLast sent: "+rejectedCommand);starting=false;awaitingStart=false;try{send("AP+STOP");}catch(Exception ignored){}if(custom!=null)customUpdate(custom.stop(SystemClock.elapsedRealtime()));finishBecause("Radio rejected a command ("+reason+")");}
 private synchronized void customUpdate(AndreasTest.Update update){try{
  for(AndreasTest.Row row:update.changed){if(row.persisted)continue;JSONObject j=customPositions.get(row.id);if(j==null){j=new JSONObject();j.put("id",row.id);j.put("time",System.currentTimeMillis()-(SystemClock.elapsedRealtime()-row.startedAt));j.put("role",role);j.put("deviceId",deviceId);j.put("kit",kit);j.put("interval",interval);j.put("sf",sf);j.put("sfMode","fixed");j.put("protocolMode","andreas");j.put("signalSource","individual_packet");j.put("radioCommandRetries",0);j.put("lat",row.own.valid?row.own.latitude:JSONObject.NULL);j.put("lon",row.own.valid?row.own.longitude:JSONObject.NULL);j.put("accuracy",row.own.valid?row.own.accuracy:JSONObject.NULL);j.put("gpsFresh",row.own.valid);customPositions.put(row.id,j);}
   LocationExchange.Measurement m=row.measurement;LocationExchange.Fix peer=m==null?null:m.peer;
   j.put("peerLat",peer!=null&&peer.valid?peer.latitude:JSONObject.NULL);j.put("peerLon",peer!=null&&peer.valid?peer.longitude:JSONObject.NULL);j.put("peerAccuracy",peer!=null&&peer.valid?peer.accuracy:JSONObject.NULL);j.put("peerUtc",peer==null?JSONObject.NULL:peer.utcSeconds);
   j.put("complete",row.complete);j.put("rxReceived",row.received());j.put("txReplyConfirmed",row.confirmed());j.put("radioFresh",true);
   LocationExchange.Signal rx=m==null?null:m.rxSignal,tx=m==null?null:m.txSignal;
   j.put("rxRssi",rx==null?JSONObject.NULL:rx.rssi);j.put("rxSnr",rx==null?JSONObject.NULL:rx.snr);j.put("txReplyRssi",tx==null?JSONObject.NULL:tx.rssi);j.put("txReplySnr",tx==null?JSONObject.NULL:tx.snr);
   if(j.getLong("time")>=current.optLong("time",-1))current=j;
   if(row.complete&&!row.persisted){json.write(j.toString());json.newLine();json.flush();long time=j.getLong("time");String[] values={utc(time),""+time,role==1?"Master":"Slave",deviceId,kit,row.id,opt(j,"lat"),opt(j,"lon"),opt(j,"accuracy"),opt(j,"gpsFresh"),opt(j,"peerLat"),opt(j,"peerLon"),opt(j,"peerAccuracy"),opt(j,"peerUtc"),""+row.received(),""+row.confirmed(),opt(j,"rxRssi"),opt(j,"rxSnr"),opt(j,"txReplyRssi"),opt(j,"txReplySnr"),""+frequency,opt(j,"sf"),""+power,"andreas","individual_packet",opt(j,"radioCommandRetries"),"fixed","", "", ""};csv.write(String.join(",",values));csv.newLine();csv.flush();points.add(j);row.persisted=true;customPositions.remove(row.id);}
  }
  for(byte[] packet:update.transmit)transmitPacket(packet);
 }catch(Exception e){message="Andreas test failed: "+e.getMessage();try{send("AP+STOP");}catch(Exception ignored){}finishBecause("Andreas test failed");}}
 private void transmitPacket(byte[] packet)throws Exception{String command=RawRadio.send(packet);JSONObject event=new JSONObject();event.put("time",System.currentTimeMillis());event.put("protocolMode","andreas");event.put("event","tx_requested");event.put("packet",command.substring(8));raw.write(event.toString());raw.newLine();raw.flush();customTx=packet.clone();customTxRow=current;packetQueued=false;packetRetryPending=false;packetRetrySent=false;packetRetries=0;packetAttempt++;send(command);}
 private synchronized void sfUpdate(SfTest.Update update){if(sfTest==null)return;try{
  for(SfTest.Row row:update.changed){if(row.persisted)continue;JSONObject j=customPositions.get(row.id);if(j==null){j=new JSONObject();j.put("id",row.id);j.put("time",row.startedAt);j.put("role",role);j.put("deviceId",deviceId);j.put("kit",kit);j.put("interval",sfStep);j.put("sf",row.sf);j.put("sfMode",sfMode);j.put("sweep",row.cycle+1);j.put("sfStep",sfStep);j.put("protocolMode","andreas");j.put("signalSource","individual_packet");j.put("radioCommandRetries",0);j.put("lat",row.own.valid?row.own.latitude:JSONObject.NULL);j.put("lon",row.own.valid?row.own.longitude:JSONObject.NULL);j.put("accuracy",row.own.valid?row.own.accuracy:JSONObject.NULL);j.put("gpsFresh",row.own.valid);customPositions.put(row.id,j);}
   LocationExchange.Fix peer=row.peer;j.put("peerLat",peer!=null&&peer.valid?peer.latitude:JSONObject.NULL);j.put("peerLon",peer!=null&&peer.valid?peer.longitude:JSONObject.NULL);j.put("peerAccuracy",peer!=null&&peer.valid?peer.accuracy:JSONObject.NULL);j.put("peerUtc",JSONObject.NULL);
   j.put("complete",row.complete);j.put("rxReceived",row.received);j.put("txReplyConfirmed",row.confirmed);j.put("txSent",row.sent);j.put("radioFresh",true);j.put("rxRssi",row.rx==null?JSONObject.NULL:row.rx.rssi);j.put("rxSnr",row.rx==null?JSONObject.NULL:row.rx.snr);j.put("txReplyRssi",row.tx==null?JSONObject.NULL:row.tx.rssi);j.put("txReplySnr",row.tx==null?JSONObject.NULL:row.tx.snr);
   if(j.getLong("time")>=current.optLong("time",-1))current=j;
   if(row.complete){json.write(j.toString());json.newLine();json.flush();String[] v={utc(row.startedAt),""+row.startedAt,role==1?"Master":"Slave",deviceId,kit,row.id,opt(j,"lat"),opt(j,"lon"),opt(j,"accuracy"),opt(j,"gpsFresh"),opt(j,"peerLat"),opt(j,"peerLon"),opt(j,"peerAccuracy"),"",""+row.received,""+row.confirmed,opt(j,"rxRssi"),opt(j,"rxSnr"),opt(j,"txReplyRssi"),opt(j,"txReplySnr"),""+frequency,""+row.sf,""+power,"andreas","individual_packet",opt(j,"radioCommandRetries"),sfMode,""+(row.cycle+1),""+row.sent,""+sfStep};csv.write(String.join(",",v));csv.newLine();csv.flush();points.add(j);row.persisted=true;customPositions.remove(row.id);}
  }
  if(update.radioSf!=sf&&sfSwitchStage==0&&running&&customTx==null){sfTarget=update.radioSf;sfSwitchStage=1;sfStopQueued=false;sfStopRetry=0;sfStopAttempt++;sfSwitchAt=SystemClock.elapsedRealtime();traceRadio("state","sf_switch_"+sf+"_to_"+sfTarget);send("AP+STOP");}
  for(byte[] packet:update.transmit){if(sfSwitchStage!=0||customTx!=null)throw new IOException("Radio was busy at the SF probe slot");transmitPacket(packet);}
 }catch(Exception e){warn("SF test failed: "+e.getMessage());if(!finishing){try{send("AP+STOP");}catch(Exception ignored){}finishBecause("SF test failed");}}}
 private static double age(Location l){return Math.max(0,(SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos())/1e9);}
 private void addGps(JSONObject j,Location l)throws Exception{j.put("lat",l==null?JSONObject.NULL:l.getLatitude());j.put("lon",l==null?JSONObject.NULL:l.getLongitude());j.put("accuracy",l==null?JSONObject.NULL:l.getAccuracy());j.put("gpsAge",l==null?JSONObject.NULL:age(l));j.put("gpsFresh",l!=null&&age(l)<=10);}
 private JSONObject capture(PacketWindows.Window w)throws Exception{JSONObject j=new JSONObject();j.put("id",w.id);j.put("time",w.start);j.put("gpsCapturedAt",System.currentTimeMillis());j.put("role",role);j.put("deviceId",deviceId);j.put("kit",kit);j.put("interval",interval);j.put("protocolMode","milesight");j.put("signalSource","firmware_average");addGps(j,fix);if(System.currentTimeMillis()-w.start>10000)j.put("gpsFresh",false);positions.put(w.id,j);current=j;return j;}
 private void captureSignal(JSONObject j,PacketWindows.Window w)throws Exception{if(latest==null)return;boolean rx=role==1?latest.downOk>0:latest.upOk>0;boolean reply=role==1?latest.upOk>0:latest.downOk>0;long rxCount=role==1?latest.downOk:latest.upOk,replyCount=role==1?latest.upOk:latest.downOk;if(w.rx&&rx&&rxCount!=j.optLong("signalRxCount",-1)){j.put("rxRssi",role==1?latest.masterRssi:latest.slaveRssi);j.put("rxSnr",role==1?latest.masterSnr:latest.slaveSnr);j.put("rxSignalTime",System.currentTimeMillis());j.put("signalRxCount",rxCount);}if(w.reply&&reply&&replyCount!=j.optLong("signalReplyCount",-1)){j.put("txReplyRssi",role==1?latest.slaveRssi:latest.masterRssi);j.put("txReplySnr",role==1?latest.slaveSnr:latest.masterSnr);j.put("txSignalTime",System.currentTimeMillis());j.put("signalReplyCount",replyCount);}}
 private synchronized void updateActive()throws Exception{PacketWindows.Window w=windows.active();JSONObject j=positions.get(w.id);if(j==null)j=capture(w);captureSignal(j,w);j.put("complete",false);j.put("rxReceived",w.rx);j.put("txReplyConfirmed",w.reply);j.put("rxPercent",windows.preview(true)==null?JSONObject.NULL:windows.preview(true));j.put("txPercent",windows.preview(false)==null?JSONObject.NULL:windows.preview(false));current=j;}
 private synchronized void publish(List<PacketWindows.Window> changed){try{for(PacketWindows.Window w:changed){if(!w.complete){if(!positions.containsKey(w.id))capture(w);continue;}JSONObject j=positions.get(w.id);if(j==null)j=capture(w);boolean valid=SystemClock.elapsedRealtime()-lastRadio<=10000;
   j.put("complete",true);j.put("rxReceived",w.rx);j.put("txReplyConfirmed",w.reply);j.put("rxPercent",valid?w.rxPercent:JSONObject.NULL);j.put("txPercent",valid?w.replyPercent:JSONObject.NULL);j.put("measured",w.measured);j.put("counterEpoch",w.epoch);j.put("radioFresh",valid);
   if(latest!=null){j.put("upSent",latest.upSent);j.put("upOk",latest.upOk);j.put("downSent",latest.downSent);j.put("downOk",latest.downOk);j.put("masterRssi",latest.masterRssi);j.put("slaveRssi",latest.slaveRssi);j.put("masterSnr",latest.masterSnr);j.put("slaveSnr",latest.slaveSnr);}
   json.write(j.toString());json.newLine();json.flush();String[] v={utc(w.start),""+w.start,role==1?"Master":"Slave",deviceId,kit,""+interval,""+w.id,""+w.epoch,opt(j,"lat"),opt(j,"lon"),opt(j,"accuracy"),opt(j,"gpsAge"),opt(j,"gpsFresh"),""+w.rx,""+w.reply,opt(j,"rxPercent"),opt(j,"txPercent"),""+w.measured,opt(j,"upSent"),opt(j,"upOk"),opt(j,"downSent"),opt(j,"downOk"),opt(j,"masterRssi"),opt(j,"slaveRssi"),""+frequency,""+sf,""+(16-power*2),opt(j,"rxRssi"),opt(j,"txReplyRssi"),opt(j,"rxSnr"),opt(j,"txReplySnr"),opt(j,"rxSignalTime"),opt(j,"txSignalTime"),"milesight","firmware_average"};csv.write(String.join(",",v));csv.newLine();csv.flush();points.add(j);positions.remove(w.id);if(j.getLong("time")>=current.optLong("time",-1))current=j;
  }}catch(Exception e){warn("Log failed: "+e.getMessage());}}
 private static String opt(JSONObject j,String key){return j.isNull(key)?"":j.optString(key,"");}
 private static String utc(long now){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date(now));}
 private void event(String type,String detail){
  if(runEvents==null)return;
  try{
   JSONObject j=new JSONObject().put("event",type).put("time",System.currentTimeMillis());
   if(detail!=null)j.put("detail",detail);
   if("ended".equals(type))j.put("count",points.count());
   runEvents.write(j.toString());runEvents.newLine();runEvents.flush();
  }catch(Exception e){try{runEvents.close();}catch(IOException ignored){}runEvents=null;}
 }
 private synchronized void beginLink(){
  long limit=sfTest!=null?2*sfTest.periodSeconds()*1000L:Math.max(12000L,3L*interval*1000);
  link.start(SystemClock.elapsedRealtime(),limit);event("started",null);
 }
 private synchronized void peerSeen(){
  String change=link.seen(SystemClock.elapsedRealtime());if(change!=null)event(change,null);
 }
 private synchronized void checkLink(){
  if(link.check(SystemClock.elapsedRealtime()))event("link_lost",probeOnLoss?"SF12 rendezvous only after the next cycle boundary":null);
 }
 private void rememberStop(String cause){if(stopCause.isEmpty())stopCause=cause;}
 private void stopBecause(String cause){rememberStop(cause);stopTest();}
 private void finishBecause(String cause){rememberStop(cause);finish();}
 private void stopTest(){packetRetryPending=false;packetAttempt++;starting=false;requested=null;awaitingStart=false;running=false;try{sfSwitchStage=0;if(sfTest!=null)sfUpdate(sfTest.stop());if(andreas&&custom!=null)customUpdate(custom.stop(SystemClock.elapsedRealtime()));if(connected){awaitingStop=true;send(andreas?"AP+STOP":"AT+PINGPONG=0");message="Stopping test…";final long attempt=++stopAttempt;handler.postDelayed(()->worker.execute(()->{if(awaitingStop&&attempt==stopAttempt){awaitingStop=false;warn("The radio did not confirm Stop. Check its connection.");stopCause=(stopCause.isEmpty()?"Stop requested":stopCause)+" · radio did not confirm Stop";finish();}}),5000);}else finish();}catch(Exception e){warn("Could not send Stop. Check the radio connection.");stopCause=(stopCause.isEmpty()?"Stop requested":stopCause)+" · radio could not be reached";finish();}}
 private synchronized void finish(){if(finishing)return;finishing=true;running=false;starting=false;awaitingStart=false;awaitingStop=false;requested=null;try{sfSwitchStage=0;if(sfTest!=null&&json!=null)sfUpdate(sfTest.stop());if(andreas&&custom!=null&&json!=null)customUpdate(custom.stop(SystemClock.elapsedRealtime()));}finally{sfInitialStop=0;sfTest=null;custom=null;customTx=null;customTxRow=null;packetRetryPending=false;packetRetrySent=false;packetQueued=false;packetAttempt++;customPositions.clear();positions.clear();windows=null;
  if(runEvents!=null){event("ended",stopCause.isEmpty()?"Test ended":stopCause);try{if(runEvents!=null)runEvents.close();}catch(IOException ignored){}runEvents=null;}
  if(json!=null&&diagnostics!=null)diagnosticsUntil=SystemClock.elapsedRealtime()+3000;for(BufferedWriter writer:new BufferedWriter[]{csv,json,raw})try{if(writer!=null)writer.close();}catch(Exception ignored){}csv=null;json=null;raw=null;if(wake!=null&&wake.isHeld())wake.release();finishing=false;}}
 private void disconnect(){closing=true;connected=false;radioReady=false;handler.removeCallbacks(poll);try{if(radio!=null)radio.close();}catch(Exception ignored){}radio=null;if(broker!=null){try{if(!broker.waitFor(2,TimeUnit.SECONDS))broker.destroy();}catch(Exception ignored){broker.destroy();}}broker=null;finish();closeDiagnostics();}
 public synchronized String snapshot(){try{JSONObject j=new JSONObject();j.put("warning",warning);j.put("warningId",warningId);j.put("protocolMode",andreas?"andreas":"milesight");j.put("role",role);j.put("sf",sf);j.put("sfMode",sfMode);j.put("sfStep",sfStep);j.put("sfPeriod",sfTest==null?0:sfTest.periodSeconds());j.put("connected",connected&&radioReady);j.put("running",running);j.put("stopping",awaitingStop);j.put("link",link.state());j.put("linkAge",link.silence(SystemClock.elapsedRealtime())/1000);j.put("everLinked",link.everLinked());j.put("probeOnLoss",probeOnLoss);j.put("probing",sfTest!=null&&sfTest.isProbing(System.currentTimeMillis()));j.put("starting",starting);j.put("message",message);j.put("file",file);j.put("radioAge",lastRadio==0?999:(SystemClock.elapsedRealtime()-lastRadio)/1000.0);j.put("sample",current);j.put("count",points.count());j.put("sfResults",points.sf.json());j.put("distance",distance);j.put("interval",interval);j.put("radioRetries",radioRetries);j.put("radioRejects",radioRejects);j.put("latest",latest==null?new JSONObject():latest.json());addGps(j,fix);return j.toString();}catch(Exception e){return "{}";}}
 public synchronized String historyAfter(String test,long after,long through){return test.equals(file)?points.after(after,through).toString():"[]";}
 public void onLocationChanged(Location l){if(!LocationManager.GPS_PROVIDER.equals(l.getProvider()))return;fix=new Location(l);if(age(l)<=10&&GPS_PENDING.equals(warning))warning="";if(running&&l.getAccuracy()<30){if(distanceFix==null)distanceFix=new Location(l);else if(l.distanceTo(distanceFix)>=Math.max(3,l.getAccuracy()/2)){distance+=l.distanceTo(distanceFix);distanceFix=new Location(l);}}}
 public void onProviderEnabled(String p){}public void onProviderDisabled(String p){warn("GPS is turned off. Enable Location to obtain test positions.");}public void onStatusChanged(String p,int s,Bundle b){}
 public String activeFile(){return running||starting||awaitingStop?file:"";}
 public void onDestroy(){closing=true;handler.removeCallbacksAndMessages(null);try{lm.removeUpdates(this);}catch(Exception ignored){}worker.execute(()->{try{if(radio!=null)send(andreas?"AP+STOP":"AT+PINGPONG=0");}catch(Exception ignored){}rememberStop("App service closed");disconnect();});worker.shutdown();live=null;super.onDestroy();}
}
