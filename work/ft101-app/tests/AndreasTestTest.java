package se.ft101.walktest;
import java.util.*;
public final class AndreasTestTest {
 private static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
 private static LocationExchange.Fix fix(long seconds,double longitude){return new LocationExchange.Fix(63,longitude,4,seconds,true);}
 public static void main(String[] args){
  AndreasTest a=new AndreasTest("123456",true,42,10,3000),b=new AndreasTest("123456",false,0,10,3000);
  a.ready(0);b.ready(0);LocationExchange.Signal signal=new LocationExchange.Signal(-96,-3);
  AndreasTest.Update first=a.tick(0,fix(1700000000,14));check(first.transmit.size()==1,"first scheduled Ping");
  AndreasTest.Row master=first.changed.get(0);
  AndreasTest.Update received=b.receive(first.transmit.get(0),100,fix(1700000000,15),signal);
  AndreasTest.Row slave=received.changed.get(0);
  AndreasTest.Update ack=a.receive(received.transmit.get(0),200,fix(1700000000,14),signal);
  check(ack.accepted&&ack.changed.size()==1,"completed reply emits exactly one changed row");
  check(master.complete&&master.confirmed()&&master.measurement.peer.longitude==15,"round trip and peer GPS");
  check(!slave.complete&&!slave.confirmed(),"Slave waits for next Ping ACK");
  AndreasTest.Update second=a.tick(10000,fix(1700000010,14.1));
  received=b.receive(second.transmit.get(0),10100,fix(1700000010,15.1),signal);
  check(slave.complete&&slave.confirmed(),"Slave ACK saved at previous position");
  check(received.changed.stream().anyMatch(r->r.id.equals(slave.id)),"ACK updates emitted");
  a.tick(13000,fix(1700000013,14.1));check(second.changed.get(0).complete&&!second.changed.get(0).received(),"lost Pong");
  check(!a.receive(received.transmit.get(0),13001,fix(1700000013,14.1),signal).accepted,"late reply not reported as paired");
  check(!second.changed.get(0).received(),"late Pong cannot repaint missed point");
  AndreasTest.Update missing=b.tick(20100,fix(1700000020,15.2));check(missing.changed.stream().anyMatch(r->r.missed),"Slave captures missing scheduled Ping");
  AndreasTest.Row gap=missing.changed.stream().filter(r->r.missed).findFirst().get();b.tick(23100,fix(1700000023,15.2));
  check(gap.complete&&!gap.received()&&!gap.confirmed(),"Slave loss row completed");
  AndreasTest.Update third=a.tick(24000,fix(1700000024,14.2));
  check(b.receive(third.transmit.get(0),24100,fix(1700000024,15.3),signal).transmit.isEmpty(),"late Ping after expected deadline ignored");
  AndreasTest.Update fourth=a.tick(34000,fix(1700000034,14.3));
  received=b.receive(fourth.transmit.get(0),34100,fix(1700000034,15.4),signal);check(received.transmit.size()==1,"recovery on next sequence");
  a.receive(received.transmit.get(0),34200,fix(1700000034,14.3),signal);
  check(fourth.changed.stream().anyMatch(r->r.measurement!=null&&r.measurement.own.longitude==14.3&&r.measurement.peer!=null&&r.measurement.peer.longitude==15.4),"fresh moving positions");
  check(a.stop(35000).transmit.isEmpty()&&b.stop(35000).transmit.isEmpty(),"stop sends no data");
  // A missing scheduled point keeps the position captured before a late Ping.
  AndreasTest walk=new AndreasTest("123456",false,0,10,3000);
  LocationExchange source=new LocationExchange("123456",true,80,10,3000);
  walk.ready(0);LocationExchange.Transmission ping=source.ping(0,fix(1700000000,14));
  walk.receive(ping.bytes,100,fix(1700000000,15),signal);source.advance(3000);
  AndreasTest.Row scheduled=walk.tick(10100,fix(1700000010,15.1)).changed.stream().filter(r->r.missed).findFirst().get();
  ping=source.ping(10000,fix(1700000010,14.1));
  AndreasTest.Update late=walk.receive(ping.bytes,11000,fix(1700000011,15.2),signal);
  check(late.accepted&&scheduled.received()&&scheduled.own.longitude==15.1,"scheduled map position retained on slightly late Ping");
  check(scheduled.measurement.own.longitude==15.2,"Pong transmits actual receive-time GPS");
  AndreasTest.Update stopped=walk.stop(11100);
  check(stopped.changed.contains(scheduled)&&scheduled.complete,"stop flushes pending rows");
  check(!walk.receive(ping.bytes,11200,fix(1700000011,15.3),signal).accepted,"stop rejects future packets");
  System.out.println("Andreas scheduling checks passed: moving positions, delayed Slave ACK, missing Ping/Pong, immutable completed losses and recovery.");
 }
}
