const fs=require('fs'),vm=require('vm'),assert=require('assert');
const elements=new Map();const element=id=>{if(!elements.has(id)){const classes=new Set(['hidden']);elements.set(id,{value:'',textContent:'',attributes:{},setAttribute(k,v){this.attributes[k]=v},classList:{toggle(k,on){if(on===undefined)on=!classes.has(k);on?classes.add(k):classes.delete(k)},add(c){classes.add(c)},remove(c){classes.delete(c)},contains(c){return classes.has(c)}},append(){},replaceChildren(){}});}return elements.get(id)};
let centred=[],panned=[],zoom=17,camera=[62,15],now=Date.now(),fitted=[];class Clock extends Date{static now(){return now;}}function layer(){let points=[];return {_layers:new Set(),style:{},addTo(parent){if(parent&&parent._layers)parent._layers.add(this);return this},setView(p,z,opts){p=Array.isArray(p)?p:[p.lat,p.lng];centred.push(p);camera=p;zoom=z;return this},panTo(p,opts){assert.equal(opts.animate,false);panned.push(p);camera=p;return this},getCenter(){return {lat:camera[0],lng:camera[1]}},distance(p,q){return Math.hypot(p.lat-q[0],p.lng-q[1])*111000},getZoom(){return zoom},setStyle(s){Object.assign(this.style,s);return this},setIcon(){return this},setLatLng(){return this},bindPopup(markup){this.popup=markup;return this},addLatLng(p){points.push(p);return this},setLatLngs(p){points=p.slice();return this},clearLayers(){this._layers.clear()},fitBounds(b){fitted.push(b)},removeLayer(l){this._layers.delete(l)},hasLayer(l){return this._layers.has(l)},getLatLngs(){return points}}}
function bounds(points=[]){return {points:points.slice(),extend(p){this.points.push(p);return this},isValid(){return this.points.length>0}};}
let resized=0;const c={console,document:{body:element('body'),getElementById:element,querySelectorAll:()=>[],createElement:element},localStorage:{getItem:()=>null,setItem(){}},window:{scrollTo(){}},L:{map:()=>Object.assign(layer(),{invalidateSize(opts){assert.equal(opts.pan,false);resized++;}}),control:{zoom:layer},tileLayer:layer,layerGroup:layer,polyline:layer,marker:layer,latLngBounds:bounds,divIcon:x=>x},Android:{historyAfter:()=>'[]',listSaved:()=>{}},Date:Clock,Math,JSON,Map,Number,alert(){}};
vm.createContext(c);vm.runInContext(fs.readFileSync('work/ft101-app/assets/settings.js','utf8'),c);vm.runInContext(fs.readFileSync('work/ft101-app/assets/app.js','utf8'),c);vm.runInContext(fs.readFileSync('work/ft101-app/assets/signal.js','utf8'),c);
assert.equal(vm.runInContext('colour(null)',c),'#8294a4');assert.equal(vm.runInContext('colour(0)',c),'#e85357');assert.equal(vm.runInContext('colour(100)',c),'#2bd39e');assert.equal(vm.runInContext('colour(50)',c),'#e8c94f');
assert.equal(vm.runInContext('pointStrength({gpsFresh:true,complete:true,rxReceived:true,rxRssi:-95,rxPercent:20},true)',c),50);
assert.equal(vm.runInContext('pointStrength({gpsFresh:true,complete:true,rxReceived:false,rxPercent:80},true)',c),0);
assert.equal(vm.runInContext('pointStrength({gpsFresh:true,complete:false,txReplyConfirmed:false},false)',c),null);
assert.equal(vm.runInContext('pointStrength({gpsFresh:true,radioFresh:false,complete:true,rxReceived:false},true)',c),null);
const rows=JSON.parse(fs.readFileSync('work/ft101-app/tests/legacy-polls.json','utf8'));c.rows=rows;const points=vm.runInContext('legacy(rows)',c);assert(points.length<rows.length/2);assert(points.some(p=>p.rxPercent===0&&p.txPercent===0));assert(points.every(p=>p.txPercent>=0&&p.txPercent<=100));
console.log(`UI tests passed: colour scale, grey pending, old-test replay ${rows.length} polls -> ${points.length} points, antenna loss reaches red`);

element('protocol-mode').value='andreas';vm.runInContext('selectProtocol();render({running:false,message:"Ready"})',c);assert(!element('start').disabled);assert.equal(element('status').textContent,'Ready');assert(element('protocol-mode').disabled===false);
element('protocol-mode').value='milesight';vm.runInContext('selectProtocol();render({running:true,role:1,message:"Paired"})',c);assert(element('protocol-mode').disabled);assert.equal(element('status').textContent,'Paired');
console.log('Both protocol modes can start; selector locks during a running test');
vm.runInContext('render({running:true,role:1,protocolMode:"andreas",message:"Paired"})',c);assert.equal(element('protocol-mode').value,'andreas');assert(element('start').disabled);assert(element('protocol-mode').disabled);

const html=fs.readFileSync('work/ft101-app/assets/index.html','utf8');assert(!html.includes('tab-help'));assert(!html.includes('id="help"'));assert(!/<p(?! id=)/.test(html));

vm.runInContext('updatePeer({protocolMode:"andreas",peerLat:63,peerLon:15,peerUtc:1700000000,peerAccuracy:4,time:1000})',c);assert(vm.runInContext('peerMarker!==null',c));
vm.runInContext('updatePeer({protocolMode:"andreas",peerLat:63,peerLon:16,peerUtc:1700000000,peerAccuracy:4,time:999})',c);assert.equal(vm.runInContext('lastPeerTime',c),1000);

let sent=null;c.Android.start=raw=>sent=JSON.parse(raw);element('protocol-mode').value='milesight';element('kit').value='123456';element('sf').value='7';element('power').value='0';element('frequency').value='867.1';
for(const seconds of [1,5,10,3600]){element('interval').value=String(seconds);sent=null;vm.runInContext('start()',c);assert.equal(sent.interval,seconds);}
element('protocol-mode').value='andreas';element('interval').value='1';sent=null;vm.runInContext('start()',c);assert.equal(sent.protocolMode,'andreas');assert.equal(sent.interval,1);element('protocol-mode').value='milesight';
for(const seconds of ['0','1.5','3601','']){element('interval').value=seconds;sent=null;vm.runInContext('start()',c);assert.equal(sent,null);assert(element('warning-text').textContent.includes('1 to 3600'));assert(!element('warning').classList.contains('hidden'));}
element('interval').value='1';element('sf').value='12';vm.runInContext('start()',c);assert.equal(sent.interval,1);assert(element('warning-text').textContent.includes('radio airtime'),'airtime warning does not silently block interval');
element('sf').value='7';element('kit').value='bad';vm.runInContext('start()',c);assert(element('warning-text').textContent.includes('exactly 6'));
vm.runInContext('render({warning:"Radio rejected the interval",warningId:1});hideWarning();render({warning:"Radio rejected the interval",warningId:1})',c);assert(element('warning').classList.contains('hidden'),'dismissed warning stays dismissed');
vm.runInContext('render({warning:"Pairing failed",warningId:2})',c);assert(!element('warning').classList.contains('hidden'));assert.equal(element('warning-text').textContent,'Pairing failed');
vm.runInContext('render({warning:"",warningId:2})',c);assert(element('warning').classList.contains('hidden'),'resolved native warning clears');
vm.runInContext('showWarning("Radio airtime advice");render({warning:"",warningId:2})',c);assert(!element('warning').classList.contains('hidden'),'native clear preserves independent UI advice');
console.log('Interval/warning checks passed: 1/5/10/3600 s, fractional/invalid rejection, airtime advice and persistent native warnings');

vm.runInContext('clear()',c);
const historyRows=Array.from({length:610},(_,i)=>({id:'session:'+i,time:1000+i*1000,role:1,protocolMode:'andreas',complete:true,gpsFresh:true,lat:62+i/10000,lon:15,peerLat:63+i/10000,peerLon:16,rxReceived:true,rxRssi:-95}));
let fetchedFrom=[];c.Android.historyAfter=(file,after,through)=>{assert.equal(file,'live');fetchedFrom.push(after);return JSON.stringify(historyRows.slice(Math.max(after,through-240),through));};
vm.runInContext('window.graphDraws=0;const originalDraw=drawSignalGraph;drawSignalGraph=()=>{window.graphDraws++;originalDraw();};lastFile="live";render({file:"live",count:300,protocolMode:"andreas",running:true});',c);
assert.equal(c.window.graphDraws,1);assert.equal(vm.runInContext('graphPoints.size',c),60);
vm.runInContext('render({file:"live",count:301,protocolMode:"andreas",running:true});render({file:"live",count:301,protocolMode:"andreas",running:true});render({file:"live",count:610,protocolMode:"andreas",running:true})',c);
assert.deepEqual(fetchedFrom,[0,300,301]);assert.equal(c.window.graphDraws,3);
assert.equal(vm.runInContext('drawn.size',c),240);assert.equal(vm.runInContext('peerPoints.size',c),240);
assert.equal(vm.runInContext('group._layers.size',c),240);assert.equal(vm.runInContext('peerDots._layers.size',c),240);
assert.equal(vm.runInContext('route.getLatLngs().length',c),240);assert.equal(vm.runInContext('peerRoute.getLatLngs().length',c),240);
assert(vm.runInContext('drawn.has("session:609")&&!drawn.has("session:369")',c));
assert(element('details').textContent.includes('610 exchanges'));
console.log('Long live trace: bounded markers, routes and graph; cursor stays monotonic after eviction and a refresh gap');
vm.runInContext('setMapFollow(false);render({gpsFresh:true,lat:63,lon:15,gpsAge:1});',c);centred=[];
vm.runInContext('toggleFollow()',c);assert.deepEqual(Array.from(centred[0]),[63,15],'enabling follow re-centres now, even without a new packet');assert.equal(element('follow').attributes['aria-pressed'],'true');
vm.runInContext('toggleFollow()',c);assert.equal(element('follow').attributes['aria-pressed'],'false');
now+=20000;vm.runInContext('render({gpsFresh:false,lat:63,lon:15,gpsAge:20})',c);centred=[];vm.runInContext('toggleFollow()',c);assert.deepEqual(Array.from(centred[0]),[63,15],'explicit follow uses last known GPS');assert(element('gps').textContent.includes('Last known'));
vm.runInContext('setMapFollow(false);render({gpsFresh:true,lat:64,lon:16,gpsAge:0});viewHistory=true;',c);centred=[];vm.runInContext('toggleFollow()',c);assert.equal(vm.runInContext('viewHistory',c),false,'GPS-follow leaves a saved-test view for the live map');assert.deepEqual(Array.from(centred[0]),[64,16]);
now+=3000;zoom=11;centred=[];panned=[];vm.runInContext('render({gpsFresh:true,lat:64.01,lon:16,gpsAge:0,accuracy:8,sample:{id:55,time:1000,gpsFresh:true,lat:63,lon:15}})',c);assert.equal(centred.length,0,'automatic tracking never resets zoom');assert.equal(zoom,11);assert.deepEqual(Array.from(panned[0]),[64.01,16],'camera uses current GPS rather than older packet coordinates');
now+=3000;panned=[];vm.runInContext('render({gpsFresh:true,lat:64.010001,lon:16,gpsAge:0,accuracy:8})',c);assert.equal(panned.length,0,'small GPS jitter does not move camera');
now+=3000;vm.runInContext('render({gpsFresh:false,lat:64.02,lon:16,gpsAge:30})',c);assert.equal(panned.length,0,'stale positions do not cause automatic camera movement');
now+=3000;vm.runInContext('render({gpsFresh:true,lat:64.03,lon:16,gpsAge:0,accuracy:400})',c);assert.equal(panned.length,0,'poor accuracy does not send camera jumping');
vm.runInContext('setMapFollow(false);render({});toggleFollow()',c);assert.deepEqual(Array.from(centred[0]),[64.03,16],'missing GPS snapshot retains last known location');
vm.runInContext('setMapFollow(false);gpsView=null;',c);centred=[];vm.runInContext('toggleFollow()',c);assert.equal(centred.length,0,'no invented location when none is known');
console.log('GPS-follow checks passed: last-known centring, current GPS camera, preserved zoom, jitter/poor/stale suppression and saved/live transition');
assert(html.indexOf('id="protocol-mode"')>html.indexOf('<section id="settings"'));assert(html.indexOf('id="choose-master"')>html.indexOf('<section id="settings"'));
const source=fs.readFileSync('work/ft101-app/assets/app.js','utf8');assert(!source.includes('Save CSV'));assert(!source.includes('Share CSV'));assert(!html.includes('load-dialog'));assert(html.includes('44')===false||html.includes('sf-info'));assert(html.includes('value="7">7 · Shorter range · ~684 B/s'));
c.saved={name:'walk-20261027-100000-1.csv',time:now,role:1,count:10,duration:10,protocolMode:'andreas'};let readCalls=0;
c.Android.readSaved=(id,name,start)=>{
 readCalls++;assert.equal(name,c.saved.name);
 const count=610,limit=240,first=start===-2?240:start===-1?480:start;
 const rows=historyRows.slice(first,first+limit);
 c.window.showSavedPage(id,{rows,start:first,count,limit,sfResults:[],lastContact:319,lastContactTime:320000,focus:start===-2?319:-1});
};
vm.runInContext('viewHistory=false;requestSavedTest(saved)',c);assert.equal(readCalls,1);assert(vm.runInContext('viewHistory',c));assert.equal(element('rx').textContent,'-95 dBm');assert.equal(element('details').textContent,'Exchanges 481–610 of 610');
vm.runInContext('jumpLastContact()',c);assert.equal(element('details').textContent,'Exchanges 241–480 of 610');assert.equal(element('replay-timeline').value,1);assert(vm.runInContext('focusMarker!=null&&graphPoints.has("session:319")',c));assert(element('signal-plot').innerHTML.includes('Last received packet'));assert(element('test-actions').classList.contains('hidden'));
vm.runInContext('seekReplay(2)',c);assert.equal(element('details').textContent,'Exchanges 481–610 of 610');
vm.runInContext('stepSavedPage(-1);stepSavedPage(-1)',c);assert.equal(element('details').textContent,'Exchanges 1–240 of 610');
vm.runInContext('stepSavedPage(1)',c);assert.equal(element('details').textContent,'Exchanges 241–480 of 610');
vm.runInContext('stepSavedPage(1)',c);assert.equal(element('details').textContent,'Exchanges 481–610 of 610');
c.Android.listSaved=id=>c.window.showSavedTests(id,[c.saved]);vm.runInContext("tab('history')",c);assert(!element('history').classList.contains('hidden'));assert(element('overview').classList.contains('hidden'));assert(element('test-actions').classList.contains('hidden'));vm.runInContext("tab('history')",c);assert(!element('history').classList.contains('hidden'),'selected pages remain open on repeat tap');
vm.runInContext("tab('overview');setMapFollow(false)",c);zoom=18;camera=[63,15];vm.runInContext("tab('settings')",c);const savedCamera=camera.slice();now+=3000;panned=[];vm.runInContext('render({gpsFresh:true,lat:64,lon:16,gpsAge:0,accuracy:8})',c);assert.equal(panned.length,0,'hidden map never follows GPS');const beforeResize=resized;vm.runInContext("tab('overview')",c);assert.equal(resized,beforeResize+1);assert.deepEqual(camera,savedCamera,'resizing the visible map preserves its camera');assert.equal(zoom,18);assert(element('test-actions').classList.contains('hidden'));assert.equal(element('tab-overview').attributes['aria-selected'],'true');
vm.runInContext("tab('settings');requestSavedTest(saved)",c);assert.equal(vm.runInContext('activeTab',c),'overview','saved tests load into the visible map');
assert(html.indexOf('id="tab-overview"')<html.indexOf('id="map"'));assert(!html.includes('id="tab-maps"'));assert(html.indexOf('<details id="maps"')>html.indexOf('<section id="settings"'));assert(html.indexOf('<details id="maps"')<html.indexOf('<section id="history"'));
console.log('Clean UI checks passed: three top pages, Settings owns offline maps, no collapsing pages, visible-map resize/camera preservation and direct replay, timeline and contact jump');

vm.runInContext('viewHistory=false;clear();updateRole(1);point({id:"peer:1",time:1000,protocolMode:"andreas",role:1,gpsFresh:false,peerLat:63,peerLon:15,peerUtc:1700000000,rxReceived:true,rxRssi:-95,complete:false},false);redrawRoutes()',c);
assert.equal(vm.runInContext('drawn.size',c),0);assert.equal(vm.runInContext('peerPoints.size',c),1,'remote route is independent of local GPS');assert.equal(vm.runInContext('peerRoute.getLatLngs().length',c),1);assert.equal(element('peer-track-label').textContent,'Show Slave track on map');
vm.runInContext('point({id:"peer:1",time:1000,protocolMode:"andreas",role:1,gpsFresh:false,peerLat:63,peerLon:15,peerUtc:1700000000,rxReceived:true,rxRssi:-95,txReplyConfirmed:true,txReplyRssi:-100,complete:true},false)',c);assert.equal(vm.runInContext('peerPoints.size',c),1,'ACK updates do not duplicate remote positions');
element('peer-track-toggle').checked=false;vm.runInContext('togglePeerTrack()',c);assert(!vm.runInContext('map.hasLayer(peerTrack)',c));assert.equal(vm.runInContext('peerPoints.size',c),1,'visibility never deletes remote recording');
vm.runInContext('point({id:"peer:2",time:2000,protocolMode:"andreas",role:1,gpsFresh:true,lat:62,lon:14,peerLat:63.01,peerLon:15,peerUtc:1700000001},false)',c);assert.equal(vm.runInContext('peerPoints.size',c),2,'remote points accumulate while hidden');assert.equal(vm.runInContext('drawn.size',c),1);
element('peer-track-toggle').checked=true;vm.runInContext('togglePeerTrack()',c);assert(vm.runInContext('map.hasLayer(peerTrack)',c));
vm.runInContext('point({id:"miss",time:3000,protocolMode:"andreas",role:1,gpsFresh:true,lat:62.01,lon:14,peerLat:null,peerLon:null,complete:true},false)',c);assert.equal(vm.runInContext('peerPoints.size',c),2,'misses never create remote positions');
vm.runInContext('load([{id:"saved:1",time:4000,protocolMode:"andreas",role:0,gpsFresh:false,peerLat:63,peerLon:15,peerUtc:1700000002}])',c);assert.equal(vm.runInContext('drawn.size',c),0);assert.equal(vm.runInContext('peerPoints.size',c),1,'saved tests replay remote positions without local GPS');assert.equal(fitted.at(-1).points.length,1,'remote-only replay fits available route');assert.equal(element('peer-track-label').textContent,'Show Master track on map');assert.equal(vm.runInContext('peerRoute.style.color',c),'#9b5de5');
assert.deepEqual(Array.from(vm.runInContext('icon(null,null,true).iconSize',c)),[30,30]);assert.deepEqual(Array.from(vm.runInContext('peerIcon(0).iconSize',c)),[24,24]);
zoom=10;vm.runInContext('gpsView={lat:63,lon:15};centreOnGps()',c);assert.equal(zoom,16,'explicit GPS centring defaults to closer view');
zoom=13;vm.runInContext('clear();map.project=([lat,lon],z)=>({x:(lat-62)*2**z*100,y:(lon-15)*2**z*100});point({id:"one",time:1000,role:1,lat:62,lon:15,gpsFresh:true,complete:true,rxReceived:true,rxRssi:0},false);point({id:"two",time:2000,role:1,lat:62.00004,lon:15,gpsFresh:true,complete:true,rxReceived:false},false);redrawRoutes()',c);
assert.equal(vm.runInContext('group._layers.size',c),1);assert(vm.runInContext('[...group._layers][0].popup.includes("1 received · 1 missed")',c));
zoom=17;vm.runInContext('redrawRoutes(true)',c);assert.equal(vm.runInContext('group._layers.size',c),2,'high zoom splits nearby points');
console.log('Peer track checks passed: independent recording, delayed updates, hide/show, no invented missing positions, remote-only replay, role colours and smaller markers');
vm.runInContext('viewHistory=true;load([{id:"saved-role",time:5000,role:0,protocolMode:"andreas",gpsFresh:false}]);role=1;selectProtocol()',c);assert.equal(element('peer-track-label').textContent,'Show Master track on map','editing future radio settings does not relabel a saved route');
vm.runInContext('load([{id:"legacy-mode",time:6000,role:0,gpsFresh:false}])',c);assert(element('peer-track-option').classList.contains('hidden'),'old compatible logs never offer a nonexistent moving peer route');
vm.runInContext('viewHistory=false;running=false;starting=false;clear()',c);element('protocol-mode').value='andreas';element('sf-mode').value='sweep';element('sf-step').value='10';element('kit').value='123456';element('sf').value='7';element('interval').value='10';element('frequency').value='869.525';
vm.runInContext('selectSfMode();start()',c);assert.equal(sent.sfMode,'sweep');assert.equal(sent.sfStep,10);assert(element('sf-fixed-field').classList.contains('hidden'));assert(!element('sf-step-field').classList.contains('hidden'));assert.equal(vm.runInContext('sfPeriod(readSettings())',c),60);
element('frequency').value='867.1';assert(vm.runInContext('sfPeriod(readSettings())',c)>=450);element('frequency').value='869.525';
for(const invalid of ['0','9','121','10.5','']){element('sf-step').value=invalid;sent=null;vm.runInContext('start()',c);assert.equal(sent,null);assert(element('warning-text').textContent.includes('10 to 120'));}
element('sf-step').value='10';element('sf-mode').value='adaptive';vm.runInContext('start()',c);assert.equal(sent.sfMode,'adaptive');assert.equal(vm.runInContext('sfPeriod(readSettings())',c),45);
vm.runInContext('clear();point({id:"sf7",time:1000,sf:7,sfMode:"sweep",role:1,gpsFresh:false,complete:true,rxReceived:true,rxRssi:-100},false);point({id:"sf12",time:2000,sf:12,sfMode:"sweep",role:1,gpsFresh:false,complete:true,rxReceived:false},false);drawSfResults([{total:4320,rx:4210,tx:4000,rssi:-100,snr:3}]);drawSignalGraph()',c);assert(!element('sf-results').classList.contains('hidden'));assert(element('sf-table').innerHTML.includes('-100 dBm'));assert(element('sf-table').innerHTML.includes('4210/4320'));assert(element('signal-plot').innerHTML.includes('SF7'));
element('protocol-mode').value='milesight';vm.runInContext('selectProtocol()',c);assert(element('sf-test-field').classList.contains('hidden'));assert.equal(vm.runInContext('readSettings().sfMode',c),'fixed');
console.log('SF UI checks passed: explicit options, step validation, visible cycle pacing, actual per-SF rows and compatible-mode separation');

assert.equal(vm.runInContext('testModeLabel({protocolMode:"andreas",sfMode:"sweep"})',c),'SF Sweep');assert.equal(vm.runInContext('testModeLabel({protocolMode:"andreas",sfMode:"adaptive"})',c),'Adaptive SF');

element('protocol-mode').value='andreas';element('sf-mode').value='sweep';element('frequency').value='869.525';vm.runInContext('selectSfMode()',c);assert.equal(element('sf-cycle').textContent,'60 s cycle');assert.equal(vm.runInContext('radioTimingWarning(readSettings())',c),'');element('frequency').value='867.1';vm.runInContext('validateSettings()',c);assert(parseInt(element('sf-cycle').textContent)>=450);assert(vm.runInContext('radioTimingWarning(readSettings())',c).includes('Airtime limit'));
