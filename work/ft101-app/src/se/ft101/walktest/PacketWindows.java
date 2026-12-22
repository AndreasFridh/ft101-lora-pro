package se.ft101.walktest;

import java.util.*;

/** Maps cumulative radio updates to expected exchange intervals, not individual packets. */
public final class PacketWindows {
 public static final int HISTORY=1;
 public static final class Window {
  public long id,start,end;public int epoch;public boolean complete,rx,reply,known=true;
  public Double rxPercent,replyPercent;public int measured;
 }
 private static final int CLOSED_TAIL=256;
 private final long interval,allowance;private final List<Window> windows=new ArrayList<>();
 private boolean master;private int epoch;private long lastRx,lastReply,lastTx,nextId;private int nextClose;
 public PacketWindows(int seconds,boolean master){if(seconds<1||seconds>3600)throw new IllegalArgumentException("Packet interval must be 1–3600 seconds.");interval=seconds*1000L;allowance=Protocol.allowanceMillis(seconds);this.master=master;}
 public List<Window> windows(){return windows;}
 public Window active(){return windows.isEmpty()?null:windows.get(windows.size()-1);}
 public Double preview(boolean receive){Window a=active();return a==null||!(receive?a.rx:a.reply)?null:100.0;}
 public void begin(long now,long ownRx,long ownTx,long peerRx,int epoch){
  this.epoch=epoch;lastRx=ownRx;lastTx=ownTx;lastReply=peerRx;newWindow(now);
  // Own counters reset on AT+PINGPONG start. Peer totals may predate this test.
  active().rx=ownRx>0;
 }
 private void newWindow(long at){Window w=new Window();w.id=nextId++;w.start=at;w.end=at+interval;w.epoch=epoch;windows.add(w);}
 public List<Window> advance(long now){return advance(now,true);}
 public List<Window> advance(long now,boolean known){List<Window> changed=new ArrayList<>();if(active()==null)return changed;
  // Create points on scheduled boundaries. Grace delays completion only, so a
  // second packet never gets collapsed into the preceding interval's point.
  while(now>=active().end){newWindow(active().end);changed.add(active());}
  while(nextClose<windows.size()&&now>=windows.get(nextClose).end+allowance){Window w=windows.get(nextClose++);w.known=known;w.complete=true;score(w);changed.add(w);}
  if(nextClose>CLOSED_TAIL){int trim=nextClose-CLOSED_TAIL;windows.subList(0,trim).clear();nextClose-=trim;}
  return changed;
 }
 public List<Window> observe(long now,long ownRx,long ownTx,long peerRx,int newEpoch){
  if(active()==null){begin(now,ownRx,ownTx,peerRx,newEpoch);return new ArrayList<>(Collections.singletonList(active()));}
  List<Window> changed=advance(now);
  if(newEpoch!=epoch||ownRx<lastRx||ownTx<lastTx||peerRx<lastReply){
   // A restart invalidates comparison with earlier cumulative counters.
   Window a=active();epoch=newEpoch;a.epoch=epoch;a.rx=false;a.reply=false;lastRx=ownRx;lastTx=ownTx;lastReply=peerRx;return changed;
  }
  Window a=active();if(ownRx>lastRx&&a.rx){
   // The first firmware send can occur immediately before its whole-second
   // clock boundary. Preserve the next reception as a separate early point.
   a.end=now;newWindow(now);a=active();changed.add(a);
  }
  if(ownRx>lastRx)a.rx=true;
  // Peer successful-receive counter is the evidence for TX delivery.
  // Never use ownTx alone, and never back-fill timed-out intervals after recovery.
  if(peerRx>lastReply)a.reply=true;
  lastRx=ownRx;lastTx=ownTx;lastReply=peerRx;return changed;
 }
 private void score(Window w){int n=0,r=0,t=0,seen=0;for(int i=nextClose-1;i>=0&&seen<HISTORY;i--){Window p=windows.get(i);if(p.epoch!=w.epoch)break;if(!p.complete)continue;seen++;if(!p.known)continue;n++;if(p.rx)r++;if(p.reply)t++;}w.measured=n;w.rxPercent=!w.known||n==0?null:100.0*r/n;w.replyPercent=!w.known||n==0?null:100.0*t/n;}
}
