package se.ft101.walktest;
import java.util.*;
public final class LocationExchangeTest {
 private static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
 private static final LocationExchange.Fix A=new LocationExchange.Fix(63.1788,14.6563,3.2,1792756000L,true),B=new LocationExchange.Fix(63.1789,14.6565,4.1,1792756001L,true);
 private static final LocationExchange.Signal RX_A=new LocationExchange.Signal(-102.3,1.75),RX_B=new LocationExchange.Signal(-111.7,-2.5);
 public static void main(String[] args){
  LocationExchange master=new LocationExchange("123456",true,42,10,3000),slave=new LocationExchange("123456",false,0,10,3000);
  LocationExchange.Transmission first=master.ping(0,A);
  LocationExchange.Reception received=slave.receive(first.bytes,120,B,RX_B);check(received!=null&&received.measurement.rxSignal.rssi==-111.7,"Slave individual RSSI");
  LocationPacket pong=LocationPacket.decode(received.response);check(pong.type==2&&pong.sequence==1&&pong.session==42&&pong.ackSequence==1,"Pong session and matching ACK");check(pong.latitude==B.latitude&&pong.accuracyDecimetres==41&&pong.peerRssiDeciDbm==-1117,"Pong fresh GPS and measured Ping signal");
  LocationExchange.Reception reply=master.receive(received.response,280,A,RX_A);check(reply!=null&&reply.measurement.complete&&reply.measurement.confirmed,"Master round trip");check(reply.measurement.rxSignal.rssi==-102.3&&reply.measurement.txSignal.rssi==-111.7,"separate signal directions");check(reply.measurement.peer.latitude==B.latitude&&reply.measurement.own.latitude==A.latitude,"exchange position snapshots");
  check(master.receive(received.response,300,A,RX_A)==null,"duplicate Pong ignored");check(slave.receive(first.bytes,400,B,RX_B)==null,"duplicate Ping ignored");
  LocationExchange.Transmission second=master.ping(10000,A);LocationPacket next=LocationPacket.decode(second.bytes);check(next.ackSequence==1&&next.peerRssiDeciDbm==-1023,"next Ping confirms previous Slave transmission with individual RSSI");
  LocationExchange.Measurement previousSlave=received.measurement;received=slave.receive(second.bytes,10120,B,RX_B);check(previousSlave.complete&&previousSlave.confirmed&&previousSlave.txSignal.rssi==-102.3,"Slave learns its TX result on next Ping");
  // Drop second Pong: local transmission alone must never become confirmed.
  check(master.advance(13000).size()==1&&!second.measurement.received&&!second.measurement.confirmed&&second.measurement.rxSignal==null&&second.measurement.txSignal==null,"lost Pong has no stale signal");
  check(master.receive(received.response,13001,A,RX_A)==null,"late reply cannot repaint timed out point");
  LocationExchange.Transmission third=master.ping(20000,LocationExchange.Fix.unknown(1792756020));
  LocationExchange.Measurement secondSlave=received.measurement;received=slave.receive(third.bytes,20120,B,RX_B);check(!secondSlave.confirmed&&secondSlave.txSignal==null,"missing acknowledgement remains missing");check(!received.measurement.peer.valid,"unknown GPS stays unknown");
  reply=master.receive(received.response,20280,A,RX_A);check(reply!=null&&reply.measurement.rxSignal.rssi==-102.3&&reply.measurement.confirmed,"recovery uses current packet signal");
  List<LocationExchange.Measurement> expired=slave.advance(23200);check(expired.size()==1&&expired.get(0)==secondSlave&&!secondSlave.confirmed,"Slave ACK deadline");
  check(slave.receive(second.bytes,24000,B,RX_B)==null,"out of order Ping ignored");
  LocationExchange foreign=new LocationExchange("654321",true,42,10,3000);check(slave.receive(foreign.ping(0,A).bytes,25000,B,RX_B)==null,"different kit ignored");
  byte[] corrupt=third.bytes.clone();corrupt[30]^=1;check(slave.receive(corrupt,26000,B,RX_B)==null,"CRC corruption ignored");
  LocationExchange replacement=new LocationExchange("123456",true,99,10,3000);check(slave.receive(replacement.ping(0,A).bytes,27000,B,RX_B)!=null,"new Master session");check(slave.receive(third.bytes,28000,B,RX_B)==null,"retired session cannot resurrect old points");
  try{master.ping(20281,A);throw new AssertionError("interval bypass");}catch(IllegalStateException expected){}
  try{master.advance(20000);throw new AssertionError("clock reversal");}catch(IllegalArgumentException expected){}
  System.out.println("Andreas exchange tests passed: two directions, fresh GPS, individual RSSI/SNR, delayed Slave ACK, loss, late/duplicate/out-of-order replies, CRC and session recovery. RF transport unavailable.");
 }
}
