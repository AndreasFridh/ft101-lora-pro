const fs=require('fs'),vm=require('vm'),assert=require('assert');const elements=new Map();
function el(id){if(!elements.has(id))elements.set(id,{value:id==='protocol-mode'?'milesight':'',textContent:'',innerHTML:'',classList:{toggle(){}}});return elements.get(id)}
const c={$:el,showWarning(){},selectSfMode(){},sfPointText:p=>p.sf!=null?` · SF${p.sf}`:'',localStorage:{getItem:()=>null,setItem(){}},Math,Map,JSON,Date,Number};vm.createContext(c);vm.runInContext(fs.readFileSync('work/ft101-app/assets/signal.js','utf8'),c);
assert.equal(vm.runInContext('strength(-125)',c),0);assert.equal(vm.runInContext('strength(-65)',c),100);assert.equal(vm.runInContext('strength(-95)',c),50);
assert.equal(vm.runInContext('signal({role:1,rxReceived:false,complete:true,masterRssi:-100},true)',c),null);
assert.equal(vm.runInContext('pointStrength({gpsFresh:true,role:1,rxReceived:false,complete:true,masterRssi:-100},true)',c),0);
assert.equal(vm.runInContext('signal({role:1,rxReceived:true,rxRssi:-105,signalSource:"firmware_average"},true)',c),-105);
assert.equal(vm.runInContext('signal({role:1,rxReceived:true,masterRssi:-90,signalSource:"firmware_average"},true)',c),null);
const fixture=JSON.parse(fs.readFileSync('work/ft101-app/tests/signal-fixture.json','utf8'));c.rows=fixture.rows;
const replay=fixture.rows;c.replay=replay;const values=vm.runInContext('replay.map(p=>displayStrength(p,true)).filter(x=>x!=null)',c);assert(values.some(x=>x>0&&x<100),'synthetic signal has intermediate colours');assert(values.some(x=>x===0),'misses remain visible');
vm.runInContext('replay.forEach(recordSignal)',c);assert(el('signal-plot').innerHTML.includes('circle'));assert(el('signal-plot').innerHTML.includes('stroke="#2bd39e"'));assert(el('signal-count').textContent.includes(' RX · '));assert.equal(vm.runInContext('graphPoints.size',c),60);
el('protocol-mode').value='andreas';vm.runInContext('selectProtocol()',c);assert(!el('start').disabled);assert.equal(el('protocol-status').textContent,'');
console.log(`Signal tests passed: ${replay.length} synthetic points, ${new Set(values).size} distinct strengths, intermediate colours, gaps instead of stale RSSI, bounded graph, protocol selection`);

vm.runInContext('clearSignals();recordSignal({id:1,time:1000,complete:true,rxReceived:true,txReplyConfirmed:true,rxRssi:0,txReplyRssi:-28});recordSignal({id:2,time:2000,complete:true,role:1,txSent:true});recordSignal({id:3,time:3000,complete:true,role:1,txSent:false})',c);
assert(el('signal-plot').innerHTML.includes('RX 0 dBm'));assert(el('signal-plot').innerHTML.includes('RX missed'));assert(el('signal-plot').innerHTML.includes('Not transmitted'));assert.equal(el('signal-count').textContent,'1/2 RX · 50%');
vm.runInContext('clearSignals();signalCards({complete:false},{complete:true,rxReceived:true,rxRssi:-27,rxSnr:13})',c);assert.equal(el('rx').textContent,'-27 dBm');assert.equal(el('rxnote').textContent,'13 dB SNR','pending retains the last measured value');
vm.runInContext('signalCards({complete:true,rxReceived:false},{complete:true,rxReceived:true,rxRssi:-27})',c);assert.equal(el('rx').textContent,'—');assert.equal(el('rxnote').textContent,'Missed');
vm.runInContext('signalCards({complete:true,rxReceived:true,rxRssi:-95,rxSnr:5})',c);assert.equal(el('rx').textContent,'-95 dBm');assert.equal(el('rxnote').textContent,'5 dB SNR');
vm.runInContext('signalCards({complete:true,rxReceived:true,rxRssi:-27})',c);assert.equal(el('rx').textContent,'-27 dBm');
vm.runInContext('signalCards({complete:true,rxReceived:true})',c);assert.equal(el('rx').textContent,'—');assert.equal(el('rxnote').textContent,'Received · no RSSI');

c.andreas=[{id:'42:1',time:1000,protocolMode:'andreas',signalSource:'individual_packet',rxReceived:true,rxRssi:-95,peerLat:63,peerLon:15}];

vm.runInContext('signalCards(andreas[0])',c);assert.equal(el('rx-label').textContent,'RX');

// The Slave's latest Ping has RX now; the previous Pong is confirmed one interval later.
vm.runInContext('clearSignals();recordSignal({id:"42:1",time:1000,protocolMode:"andreas",complete:true,rxReceived:true,txReplyConfirmed:true,rxRssi:-95,txReplyRssi:-107});signalCards({id:"42:2",time:2000,protocolMode:"andreas",complete:false,rxReceived:true,txReplyConfirmed:false,rxRssi:-90});',c);
assert.equal(el('rx').textContent,'-90 dBm');assert.equal(el('tx').textContent,'-107 dBm','Slave shows the previous confirmed peer signal while its new Pong awaits ACK');
const held=[el('rx').textContent,el('tx').textContent,el('rxnote').textContent,el('txnote').textContent];
for(let i=0;i<5;i++)vm.runInContext('signalCards({id:"42:3",time:3000,protocolMode:"andreas",complete:false,rxReceived:false,txReplyConfirmed:false})',c);
assert.deepEqual([el('rx').textContent,el('tx').textContent,el('rxnote').textContent,el('txnote').textContent],held,'pending updates never blank either channel');
vm.runInContext('recordSignal({id:"42:2",time:2000,protocolMode:"andreas",complete:true,rxReceived:true,txReplyConfirmed:true,rxRssi:-90,txReplyRssi:-101});signalCards({id:"42:3",time:3000,protocolMode:"andreas",complete:false})',c);
assert.equal(el('tx').textContent,'-101 dBm','delayed Slave ACK updates only the confirmed peer reading');
vm.runInContext('signalCards({id:"42:3",time:3000,complete:true,rxReceived:false,txReplyConfirmed:false})',c);assert.equal(el('rx').textContent,'—');assert.equal(el('tx').textContent,'—');assert.equal(el('txnote').textContent,'Missed');
vm.runInContext('signalCards({id:"42:2",time:2000,complete:true,rxReceived:true,txReplyConfirmed:true,rxRssi:-90,txReplyRssi:-101})',c);assert.equal(el('tx').textContent,'—','older confirmations cannot repaint a newer loss');
vm.runInContext('clearSignals();signalCards({id:"new:1",time:4000,complete:false,rxReceived:true,rxRssi:-95})',c);assert.equal(el('rx').textContent,'-95 dBm');assert.equal(el('tx').textContent,'—','new tests never inherit old peer readings');
console.log('Held signal checks passed: Master pending updates, independent Slave ACKs, completed misses, ordering and new-test reset');
