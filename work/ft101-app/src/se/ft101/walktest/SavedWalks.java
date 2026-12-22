package se.ft101.walktest;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** File scans run off the UI thread and never send an entire test to the WebView. */
final class SavedWalks {
 static boolean validName(String name){return name!=null&&name.matches("walk-[0-9-]+\\.csv");}
 private static File file(File dir,String name,String suffix){return new File(dir,name.replace(".csv",suffix));}
 private static BufferedReader reader(File file)throws IOException{
  return new BufferedReader(new InputStreamReader(new FileInputStream(file),StandardCharsets.UTF_8),32*1024);
 }
 private static JSONObject row(String line){
  try{return new JSONObject(line);}catch(JSONException e){return null;}
 }
 static final long LATEST=-1,LAST_CONTACT=-2;
 // The activity owns this small index cache; all calls run on the same worker.
 static final class Library {
  private final Map<File,Index> recent=new LinkedHashMap<File,Index>(8,.75f,true){
   @Override protected boolean removeEldestEntry(Map.Entry<File,Index> entry){return size()>8;}
  };
  private Index index(File json)throws IOException{
   long size=json.length(),modified=json.lastModified();
   Index cached=recent.get(json);
   if(cached!=null&&cached.size==size&&cached.modified==modified)return cached;
   Index loaded=new Index(json,size,modified);
   recent.put(json,loaded);
   return loaded;
  }
  JSONArray list(File dir,String active)throws JSONException,IOException{
   JSONArray result=new JSONArray();
   File[] files=dir.listFiles(f->validName(f.getName()));
   if(files==null)return result;
   Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
   for(File csv:files){
    String name=csv.getName();boolean running=name.equals(active);
    Index index=index(file(dir,name,".jsonl"));
    JSONObject entry=index.summary().put("name",name).put("active",running);
    JSONObject begin=index.first;
    entry.put("time",begin==null?csv.lastModified():begin.optLong("time",csv.lastModified()));
    if(begin!=null){
     if(begin.has("role"))entry.put("role",begin.get("role"));
     entry.put("protocolMode",begin.optString("protocolMode","milesight")).put("sfMode",begin.optString("sfMode","fixed"));
    }
    entry.put("ended",running?"In progress":endReason(file(dir,name,".events.jsonl")));
    result.put(entry);
   }
   return result;
  }
  JSONObject page(File dir,String name,long request)throws IOException,JSONException{
   if(!validName(name))throw new IOException("Invalid test name");
   File json=file(dir,name,".jsonl");
   Index index=index(json);
   long focus=request==LAST_CONTACT?index.lastContact:-1;
   long chosen=request==LAST_CONTACT?focus:request;
   int page=index.offsets.isEmpty()?0:chosen<0?index.offsets.size()-1:(int)Math.min(index.offsets.size()-1,chosen/WalkHistory.LIMIT);
   List<JSONObject> selected=new ArrayList<>(WalkHistory.LIMIT);
   if(!index.offsets.isEmpty()){
    int available=(int)Math.min(WalkHistory.LIMIT,index.count-(long)page*WalkHistory.LIMIT);
    try(Lines in=new Lines(json,index.offsets.get(page),index.size)){
     String line;
     while(selected.size()<available&&(line=in.next())!=null){
      JSONObject item=row(line);if(item!=null)selected.add(item);
     }
    }
   }
   recoverSignals(file(dir,name,".raw.jsonl"),selected,page==0);
   return index.summary().put("start",(long)page*WalkHistory.LIMIT).put("limit",WalkHistory.LIMIT)
    .put("focus",focus).put("rows",new JSONArray(selected)).put("sfResults",index.stats.json())
    .put("ended",endReason(file(dir,name,".events.jsonl")));
  }
 }
 static JSONArray list(File dir)throws IOException,JSONException{return new Library().list(dir,"");}
 static JSONObject page(File dir,String name,long start)throws IOException,JSONException{return new Library().page(dir,name,start);}
 private static String endReason(File events)throws IOException{
  String reason="End not recorded";
  if(events.isFile())try(BufferedReader in=reader(events)){
   String line;
   while((line=in.readLine())!=null){
    JSONObject event=row(line);
    if(event!=null&&"ended".equals(event.optString("event")))reason=event.optString("detail","Test ended");
   }
  }
  return reason;
 }
 private static final class Index {
  final long size,modified;
  final List<Long> offsets=new ArrayList<>();
  final WalkHistory.SfResults stats=new WalkHistory.SfResults();
  JSONObject first;
  long count,received,considered,unknown,lastContact=-1,lastContactTime,endTime;
  int endInterval;
  Index(File file,long size,long modified)throws IOException{
   this.size=size;this.modified=modified;
   if(size==0)return;
   try(Lines in=new Lines(file,0,size)){
    long offset;String line;
    while((line=in.next())!=null){
     offset=in.lineStart;
     JSONObject item=row(line);if(item==null)continue;
     if(count%WalkHistory.LIMIT==0)offsets.add(offset);
     if(first==null)first=item;
     long at=item.optLong("time",0);
     if(at>=endTime){endTime=at;endInterval=item.optInt("interval",0);}
     boolean rx=item.optBoolean("rxReceived",false);
     boolean measured=item.has("rxReceived")&&item.optBoolean("radioFresh",true)
      &&(item.optBoolean("txSent",true)||item.optInt("role")!=1||rx);
     if(measured){considered++;if(rx)received++;}else unknown++;
     if(rx&&at>=lastContactTime){lastContact=count;lastContactTime=at;}
     stats.add(item);count++;
    }
   }
  }
  JSONObject summary()throws JSONException{
   long begin=first==null?0:first.optLong("time",0);
   return new JSONObject().put("count",count).put("received",received).put("considered",considered).put("unknown",unknown)
    .put("duration",begin==0?0:Math.max(0,(endTime-begin)/1000)+endInterval)
    .put("lastContact",lastContact).put("lastContactTime",lastContactTime);
  }
 }
 /** UTF-8 line reader with byte offsets. A scan sees a fixed prefix, even for a live file. */
 private static final class Lines implements Closeable {
  private final FileInputStream source;
  private final byte[] buffer=new byte[32768];
  private final ByteArrayOutputStream split=new ByteArrayOutputStream(1024);
  private final long end;
  private int cursor,limit;
  private long position,lineStart;
  Lines(File file,long start,long end)throws IOException{
   this.end=end;position=start;source=new FileInputStream(file);
   try{source.getChannel().position(start);}catch(IOException e){source.close();throw e;}
  }
  String next()throws IOException{
   if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
   lineStart=position;split.reset();
   while(position<end){
    if(cursor>=limit){
     cursor=0;limit=source.read(buffer,0,(int)Math.min(buffer.length,end-position));
     if(limit<=0)return null;
    }
    int next=cursor;
    while(next<limit&&buffer[next]!='\n')next++;
    int n=next-cursor;
    if(next<limit){
     String line;
     if(split.size()==0)line=new String(buffer,cursor,n,StandardCharsets.UTF_8);
     else{split.write(buffer,cursor,n);line=new String(split.toByteArray(),StandardCharsets.UTF_8);}
     position+=n+1;cursor=next+1;return line;
    }
    split.write(buffer,cursor,n);position+=n;cursor=next;
   }
   // The last line may be in the middle of a live append. A complete JSON row can still be read.
   return split.size()==0?null:new String(split.toByteArray(),StandardCharsets.UTF_8);
  }
  public void close()throws IOException{source.close();}
 }
 private static void recoverSignals(File raw,List<JSONObject> selected,boolean firstPage)throws IOException,JSONException{
  if(!raw.isFile()||selected.isEmpty())return;
  List<JSONObject> old=new ArrayList<>();
  long end=0;
  for(JSONObject item:selected)if(!item.has("signalSource")){
   item.put("signalSource","firmware_average");
   old.add(item);
   end=Math.max(end,end(item));
  }
  if(old.isEmpty())return;
  try(BufferedReader in=reader(raw)){
   JSONObject prev=null;
   String line;
   while((line=in.readLine())!=null){
    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    JSONObject event=row(line);
    if(event==null||event.optInt("state")!=3)continue;
    long at=event.optLong("time");
    if(at>=end)break;
    if(prev!=null){
     boolean master=event.optInt("role")==1;
     String rxCounter=master?"downOk":"upOk",txCounter=master?"upOk":"downOk";
     boolean rx=event.optLong(rxCounter)>prev.optLong(rxCounter),tx=event.optLong(txCounter)>prev.optLong(txCounter);
     if(rx||tx)for(JSONObject item:old){
      long begin=item.optLong("time")+(firstPage&&item==selected.get(0)?0:3000);
      if(at<begin||at>=end(item))continue;
      if(rx&&item.optBoolean("rxReceived"))copySignal(item,event,master?"master":"slave","rx",at);
      if(tx&&item.optBoolean("txReplyConfirmed"))copySignal(item,event,master?"slave":"master","txReply",at);
     }
    }
    prev=event;
   }
  }
 }
 private static long end(JSONObject row){return row.optLong("time")+row.optInt("interval",10)*1000L+3000;}
 private static void copySignal(JSONObject row,JSONObject event,String unit,String target,long at)throws JSONException{
  Object rssi=event.opt(unit+"Rssi"),snr=event.opt(unit+"Snr");
  if(rssi!=null)row.put(target+"Rssi",rssi);
  if(snr!=null)row.put(target+"Snr",snr);
  row.put(target.equals("rx")?"rxSignalTime":"txSignalTime",at);
 }
}
