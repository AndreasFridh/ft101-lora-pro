const $=id=>document.getElementById(id);let follow=true,viewHistory=false,running=false,starting=false,stopping=false,role=0,lastFile='',lastCount=0,completed=null,lastSample='';let marker=null,peerMarker=null,lastPeerTime=0,savedName='',gpsView=null,followNeedsCentre=true,lastMapMove=0,activeTab='overview',overviewCamera=null;
const MAP_LIMIT=240;
let routeDirty=false,peerRouteDirty=false,focusMarker=null,savedRequest=0,replay=null,replayPage=null,replayLoading=false;
try{const cached=JSON.parse(localStorage.getItem('lastMapLocation'));if(validGps(cached))gpsView=cached;}catch(e){}
try{if(Android.mapLocation)rememberGps(JSON.parse(Android.mapLocation()));}catch(e){}
function validGps(p){return p&&Number.isFinite(p.lat)&&Number.isFinite(p.lon)&&Math.abs(p.lat)<=90&&Math.abs(p.lon)<=180;}
function rememberGps(s){if(!validGps(s))return;const fixAt=Date.now()-Math.max(0,Number(s.gpsAge)||0)*1000;if(gpsView&&fixAt<gpsView.fixAt-500)return;gpsView={lat:s.lat,lon:s.lon,accuracy:s.accuracy,fixAt,fresh:!!s.gpsFresh};try{localStorage.setItem('lastMapLocation',JSON.stringify(gpsView));}catch(e){}}
const map=L.map('map',{zoomControl:false}).setView(validGps(gpsView)?[gpsView.lat,gpsView.lon]:[62,15],validGps(gpsView)?16:5);L.control.zoom({position:'bottomright'}).addTo(map);const onlineTiles=L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'}).addTo(map);
const group=L.layerGroup().addTo(map),route=L.polyline([],{color:'#2997ff',weight:3,opacity:.7}).addTo(map);const drawn=new Map();
let showPeerTrack=localStorage.getItem('showPeerTrack')!=='false',mapRole=role;
const peerTrack=L.layerGroup(),peerDots=L.layerGroup().addTo(peerTrack),peerRoute=L.polyline([],{color:'#9b5de5',weight:3,opacity:.8,dashArray:'6 4'}).addTo(peerTrack),peerPoints=new Map();if(showPeerTrack)peerTrack.addTo(map);
function colour(p){if(p==null||!Number.isFinite(p))return '#8294a4';const stops=[[232,83,87],[232,201,79],[43,211,158]];let v=Math.max(0,Math.min(100,p))/50,a=v<1?stops[0]:stops[1],b=v<1?stops[1]:stops[2],t=v<1?v:v-1;return '#'+a.map((x,i)=>Math.round(x+(b[i]-x)*t).toString(16).padStart(2,'0')).join('')}
function unitName(r){return Number(r)===1?'Master':'Slave'}
function unitColour(r){return Number(r)===1?'#9b5de5':'#2997ff'}
function peerTrackControls(r=mapRole,mode=$('protocol-mode').value){mapRole=Number(r);showLossOptions(r);$('peer-track-label').textContent=`Show ${unitName(mapRole===1?0:1)} track on map`;$('peer-track-toggle').checked=showPeerTrack;$('peer-track-option').classList.toggle('hidden',mode!=='andreas');route.setStyle({color:unitColour(mapRole)});peerRoute.setStyle({color:unitColour(mapRole===1?0:1)});}
function togglePeerTrack(){showPeerTrack=!!$('peer-track-toggle').checked;localStorage.setItem('showPeerTrack',String(showPeerTrack));if(showPeerTrack)peerTrack.addTo(map);else map.removeLayer(peerTrack);}
function icon(rx,tx,current=false,unitRole=role,outcome='waiting'){const name=unitName(unitRole),kind=name.toLowerCase(),signal=`background:linear-gradient(90deg,${colour(rx)} 50%,${colour(tx)} 50%)`;return L.divIcon({className:'',html:current?`<div class="unit-marker unit-${kind}" title="${name}"><div class="split-marker" style="${signal}"></div><span class="unit-label">${name[0]}</span></div>`:`<div class="split-marker unit-${kind}" title="${name}: ${stateText[outcome]}" style="${signal};border-color:var(--unit-colour)">${outcome==='missed'?'×':outcome==='received'?'·':''}</div>`,iconSize:current?[30,30]:[26,26],iconAnchor:current?[15,15]:[13,13]})}
function peerIcon(unitRole){const name=unitName(unitRole);return L.divIcon({className:'',html:`<div class="peer-marker unit-${name.toLowerCase()}" title="${name}">${name[0]}</div>`,iconSize:[24,24],iconAnchor:[12,12]})}
const ownVisual=new Map(),peerVisual=new Map();
function putPoint(history,key,point){
 history.set(key,point);
 if(history.size>MAP_LIMIT)history.delete(history.keys().next().value);
}
function clusterKeyFor(position,zoom){
 if(typeof map.project!=='function')return null;
 const pixel=map.project(position,zoom),size=zoom<16?52:zoom<18?44:36;
 return Math.floor(pixel.x/size)+':'+Math.floor(pixel.y/size);
}
function syncDots(history,visual,layer){
 const buckets=new Map(),zoom=map.getZoom();
 for(const [id,p] of history){
  const key=clusterKeyFor(p.position,zoom)??'single:'+id;
  if(!buckets.has(key))buckets.set(key,[]);
  buckets.get(key).push(p);
 }
 for(const [key,current] of visual)if(!buckets.has(key)){layer.removeLayer(current.marker);visual.delete(key);}
 for(const [key,items] of buckets){
  const existing=visual.get(key),first=items[0],n=items.length;
  const signature=n===1?first.marker:items.map(p=>p.key+':'+p.outcome).join('|');
  if(existing?.signature===signature)continue;
  if(existing)layer.removeLayer(existing.marker);
  let dot=first.marker;
  if(n>1){
   const rx=items.filter(p=>p.outcome==='received').length,miss=items.filter(p=>p.outcome==='missed').length;
   const rest=n-rx-miss,kind=rx===n?'received':miss===n?'missed':'mixed',name=unitName(first.role);
   const label=`${name}: ${rx} received, ${miss} missed${rest?', '+rest+' other':''}`;
   const mean=axis=>items.reduce((total,p)=>total+p.position[axis],0)/n;
   const glyph=kind==='received'?'✓':kind==='missed'?'×':'';
   dot=L.marker([mean(0),mean(1)],{title:label,alt:label,icon:L.divIcon({className:'',html:`<div class="map-cluster ${kind}">${glyph}${n}</div>`,iconSize:[35,35],iconAnchor:[17,17]})})
    .bindPopup(`<strong>${name} · ${n} points</strong><br>${rx} received · ${miss} missed${rest?`<br>${rest} pending, unavailable or unsent`:''}`);
  }
  dot.addTo(layer);visual.set(key,{signature,marker:dot});
 }
}
function redrawRoutes(force=false){
 const path=history=>[...history.values()].sort((a,b)=>a.time-b.time).map(p=>p.position);
 if(routeDirty){route.setLatLngs(path(drawn));}
 if(peerRouteDirty){peerRoute.setLatLngs(path(peerPoints));}
 if(routeDirty||force)syncDots(drawn,ownVisual,group);
 if(peerRouteDirty||force)syncDots(peerPoints,peerVisual,peerDots);
 routeDirty=peerRouteDirty=false;
}
map.on?.('zoomend',()=>redrawRoutes(true));
function point(p,redraw=true){
 recordSignal(p,redraw);updatePeer(p);
 if(p.gpsFresh&&validGps(p)){
  const key=p.id??p.time,outcome=readingState(p,true),position=[p.lat,p.lon];
  const image=icon(pointStrength(p,true),pointStrength(p,false),false,p.role,outcome);
  let entry=drawn.get(key);
  if(!entry){
   entry={key,position,time:p.time,marker:L.marker(position,{icon:image,title:stateText[outcome],alt:stateText[outcome]}),outcome,role:p.role};
   putPoint(drawn,key,entry);routeDirty=true;
  }else{entry.marker.setIcon(image);if(entry.outcome!==outcome){entry.outcome=outcome;routeDirty=true;}}
  entry.marker.bindPopup(`${clockTime(p.time)} · ${unitName(p.role)}${sfPointText(p)}<br>RX: ${signalText(p,true)} · Peer RX: ${signalText(p,false)}<br>GPS ±${Math.round(p.accuracy)} m`);
 }
 if(redraw)redrawRoutes();
}
function clear(){
 if(peerMarker){map.removeLayer(peerMarker);peerMarker=null}
 if(focusMarker){map.removeLayer(focusMarker);focusMarker=null;}
 lastPeerTime=0;peerDots.clearLayers();peerVisual.clear();peerPoints.clear();
 clearSignals();group.clearLayers();ownVisual.clear();drawn.clear();
 routeDirty=peerRouteDirty=true;redrawRoutes();
 lastCount=0;completed=null;lastSample='';
}
function legacy(rows){if(!rows.length||rows[0].id!=null)return rows;const out=[],secs=rows[0].interval||10;let start=null,prev=null,w=null;for(const p of rows){if(p.state!==3)continue;if(start==null)start=p.time;let slot=Math.floor((p.time-start)/(secs*1000));if(!w||slot!==w.id){if(w){w.complete=true;out.push(w)}w={...p,id:slot,complete:false,rxReceived:false,txReplyConfirmed:false};}if(prev){const master=p.role===1;if((master?p.downOk:p.upOk)>(master?prev.downOk:prev.upOk))w.rxReceived=true;if((master?p.upOk:p.downOk)>(master?prev.upOk:prev.downOk))w.txReplyConfirmed=true;}prev=p;}if(w){w.complete=true;out.push(w)}out.forEach((p,i)=>{p.rxPercent=p.rxReceived?100:0;p.txPercent=p.txReplyConfirmed?100:0;p.measured=1});return out;}
function load(rows,focus=null){
 setMapFollow(false);clear();rows=legacy(rows).sort((a,b)=>a.time-b.time);
 if(!rows.length)return;
 peerTrackControls(rows[0].role??role,rows[0].protocolMode||'milesight');
 rows.forEach(p=>point(p,false));redrawRoutes();
 const focused=focus==null?-1:rows.findIndex(p=>(p.id??p.time)===focus);
 if(focused>=0){
  const left=Math.min(Math.max(0,focused-30),Math.max(0,rows.length-60));
  graphRows(rows.slice(left,left+60),focus);cardReadings.rx=cardReadings.tx=null;
 }else drawSignalGraph();
 completed=focused>=0?rows[focused]:rows[rows.length-1];
 const bounds=L.latLngBounds(route.getLatLngs());if(showPeerTrack)peerPoints.forEach(p=>bounds.extend(p.position));
 if(bounds.isValid())map.fitBounds(bounds,{padding:[30,30],maxZoom:18});
 if(focused>=0){
  const position=drawn.get(focus)?.position||(showPeerTrack?peerPoints.get(focus)?.position:null);
  if(position){focusMarker=L.marker(position,{title:'Last received packet',alt:'Last received packet',zIndexOffset:1100}).addTo(map).bindPopup('Last received packet · '+clockTime(completed.time));focusMarker.openPopup?.();}
 }
 signalCards(completed);
}
function updateRole(r){role=r;$('choose-master').classList.toggle('chosen',r===1);$('choose-slave').classList.toggle('chosen',r===0);if(!viewHistory)peerTrackControls(r)}function setRole(r){if(running||starting||stopping)return;updateRole(r);localStorage.setItem('chosenRole',String(r))}
function updatePeer(p){
 if(!p||p.protocolMode!=='andreas'||!validGps({lat:p.peerLat,lon:p.peerLon}))return;
 const peerRole=Number(p.role??role)===1?0:1,position=[p.peerLat,p.peerLon],key=p.id??p.time,time=Number(p.peerUtc)>0?p.peerUtc*1000:p.time;
 const outcome=readingState(p,false),image=icon(displayStrength(p,false),displayStrength(p,true),false,peerRole,outcome);
 let saved=peerPoints.get(key);
 if(!saved){
  saved={key,position,time,marker:L.marker(position,{icon:image,title:stateText[outcome],alt:stateText[outcome]}),role:peerRole,outcome};
  putPoint(peerPoints,key,saved);peerRouteDirty=true;
 }else{saved.marker.setIcon(image);if(saved.outcome!==outcome){saved.outcome=outcome;peerRouteDirty=true;}}
 const popup=`${unitName(peerRole)} · ${clockTime(time)}${sfPointText(p)}<br>RX: ${signalText(p,false)} · Peer RX: ${signalText(p,true)}<br>GPS ±${Math.round(p.peerAccuracy||0)} m`;
 saved.marker.bindPopup(popup);
 if(p.time<lastPeerTime)return;
 lastPeerTime=p.time;
 if(!peerMarker)peerMarker=L.marker(position,{icon:peerIcon(peerRole),zIndexOffset:900}).addTo(map);
 else peerMarker.setLatLng(position);
 peerMarker.bindPopup(popup);
}
function shortDuration(seconds){
 let n=Math.max(0,Math.floor(Number(seconds)||0)),days=Math.floor(n/86400),hours=Math.floor(n/3600)%24,min=Math.floor(n/60)%60;
 return days?`${days}d ${hours}h`:hours?`${hours}h ${min}m`:min?`${min}m ${n%60}s`:`${n}s`;
}
const clockTime=t=>new Date(t).toLocaleTimeString('en-GB');
function linkStatus(s){
 const show=running&&!viewHistory&&!replayLoading;
 $('link-status').classList.toggle('hidden',!show);
 if(!show)return;
 const mode=s.link||'waiting',lost=mode==='lost',age=shortDuration(s.linkAge);
 const title=lost?(s.everLinked?'Contact lost':'No contact'):mode==='linked'?'Peer connected':'Waiting for peer';
 if($('link-title').textContent!==title)$('link-title').textContent=title;
 $('link-status').setAttribute('data-link',mode);
 $('link-age').textContent=(s.everLinked?`Last packet ${age} ago`:`No packet yet · ${age}`)+(s.probing?' · SF12 only':lost&&s.probeOnLoss?' · SF12 only from next cycle':'');
}
function syncActions(){const replaying=viewHistory||replayLoading;$('test-actions').classList.toggle('hidden',activeTab!=='overview'||replaying);document.body.classList.toggle('replaying',replaying);}
function render(s){rememberGps(s);if(s.warning&&String(s.warningId)!==seenWarningId){seenWarningId=String(s.warningId);nativeWarningText=s.warning;showWarning(s.warning);}else if(s.warning===''&&nativeWarningText){if($('warning-text').textContent===nativeWarningText)hideWarning();nativeWarningText='';}if(window.mapTick)window.mapTick();running=!!s.running;starting=!!s.starting;stopping=!!s.stopping;const busy=running||starting||stopping;if((running||starting)&&['milesight','andreas'].includes(s.protocolMode))$('protocol-mode').value=s.protocolMode;$('status').textContent=s.message||'Ready';$('start').classList.toggle('hidden',busy);$('stop').classList.toggle('hidden',!busy);$('stop').disabled=stopping;$('stop').textContent=stopping?'Saving…':starting?'Cancel':'Stop Test';$('protocol-mode').disabled=busy;$('start').disabled=busy;$('mode').textContent=viewHistory?'Saved test':running?(s.role===1?'● Master':'● Slave'):starting?'Starting…':'Ready';if(running)updateRole(s.role);['choose-master','choose-slave'].forEach(k=>$(k).disabled=busy);['kit','frequency','sf','power','interval','sf-mode','sf-step','link-loss'].forEach(k=>$(k).disabled=busy);
 linkStatus(s);syncActions();
 if(gpsView){const age=Math.max(0,(Date.now()-gpsView.fixAt)/1000);$('gps').textContent=`${gpsView.fresh&&age<=10?'GPS ●':'GPS ○ Last known'}${Number.isFinite(gpsView.accuracy)?` ±${Math.round(gpsView.accuracy)} m`:''} · ${Math.round(age)} s`;}else $('gps').textContent='GPS: waiting';
 if(viewHistory){$('mode').textContent='Saved test';$('status').textContent=savedName;return;}
 if(replayLoading){$('status').textContent='Opening saved test…';return;}
 const file=s.file||'',count=s.count||0,p=s.sample||{};
 if(file!==lastFile||count<lastCount){clear();lastFile=file;}
 if(activeTab!=='overview')return;
 let changed=false;
 if(count>lastCount){
  const h=JSON.parse(Android.historyAfter(file,lastCount,count)).sort((a,b)=>a.time-b.time);
  h.forEach(row=>point(row,false));
  if(h.length)completed=h[h.length-1];
  lastCount=count;changed=h.length>0;
 }
 if(p.id!=null){
  const sample=JSON.stringify(p);
  if(sample!==lastSample){
   if((p.id??p.time)!==(completed?.id??completed?.time)||sample!==JSON.stringify(completed)){point(p,false);changed=true;}
   lastSample=sample;
  }
 }
 redrawRoutes();updateMapGps();
 if(marker)marker.setIcon(icon(s.radioAge<10?pointStrength(p,true):null,s.radioAge<10?pointStrength(p,false):null,true,p.role??s.role??role));
 if(changed)drawSignalGraph();
 drawSfResults(s.sfResults);signalCards(p.id!=null?p:completed,completed);
 $('details').textContent=`${Math.round(s.distance||0)} m · ${count} exchanges · ${s.interval||10} s${s.sf!=null?` · SF${s.sf}`:''}${count>MAP_LIMIT?` · Map: latest ${MAP_LIMIT}`:''}${s.radioRetries?` · ${s.radioRetries} radio ${s.radioRetries===1?'retry':'retries'}`:''}`;
}
function start(){const cfg=readSettings(),errors=settingsErrors(cfg);if(errors.length){showWarning(errors.join('\n'));return;}hideWarning();const timing=radioTimingWarning(cfg);if(timing)showWarning(timing);localStorage.setItem('settings',JSON.stringify(cfg));exitReplay();clear();Android.start(JSON.stringify(cfg));}
function setMapFollow(enabled){if(enabled&&!follow)followNeedsCentre=true;follow=!!enabled;const button=$('follow');button.textContent=follow?'◎ Following GPS':'◎ Follow GPS';button.classList.toggle('following',follow);button.setAttribute('aria-pressed',String(follow));button.setAttribute('aria-label',follow?'Stop following GPS':'Follow GPS');}
function centreOnGps(){if(!validGps(gpsView))return false;const position=[gpsView.lat,gpsView.lon];if(!marker)marker=L.marker(position,{icon:icon(null,null,true,role),zIndexOffset:1000}).addTo(map);else marker.setLatLng(position);map.setView(position,Math.max(16,map.getZoom()),{animate:false});followNeedsCentre=false;lastMapMove=Date.now();return true;}
function updateMapGps(){if(activeTab!=='overview'||!validGps(gpsView))return;if(follow&&followNeedsCentre){centreOnGps();return;}const fresh=gpsView.fresh&&Date.now()-gpsView.fixAt<=10000;if(!fresh)return;const position=[gpsView.lat,gpsView.lon];if(!marker)marker=L.marker(position,{icon:icon(null,null,true,role),zIndexOffset:1000}).addTo(map);else marker.setLatLng(position);if(!follow||Date.now()-lastMapMove<2000||gpsView.accuracy>100)return;const centre=map.getCenter(),distance=map.distance(centre,position);if(distance>=Math.max(6,Math.min(30,(gpsView.accuracy||0)/2))){map.panTo(position,{animate:false});lastMapMove=Date.now();}}
function exitReplay(){
 if(!viewHistory&&!replay)return;
 viewHistory=false;replay=null;replayLoading=false;replayPage=null;savedRequest++;
 $('replay-controls').classList.add('hidden');$('replay-summary').classList.add('hidden');syncActions();clear();
}
function showLive(){exitReplay();tab('overview');setMapFollow(true);centreOnGps();}
function toggleFollow(){const enabled=!follow;if(enabled&&viewHistory){showLive();return;}setMapFollow(enabled);if(enabled)centreOnGps();}
function testModeLabel(t){return t.sfMode==='sweep'?'SF Sweep':t.sfMode==='adaptive'?'Adaptive SF':t.protocolMode==='andreas'?'Andreas':'Milesight';}
function testSummary(t){const date=new Date(t.time);return `${Number.isFinite(date.getTime())?date.toLocaleString('en-GB',{day:'2-digit',month:'short',year:'numeric',hour:'2-digit',minute:'2-digit'}):t.name} · ${t.role==null?'Test':unitName(t.role)}`;}
function requestSavedTest(t){
 if(t.count===0)return;
 exitReplay();tab('overview');replay=t;readSavedPage(-1);
}
function dateTime(t){return t?new Date(t).toLocaleString('en-GB',{day:'2-digit',month:'short',hour:'2-digit',minute:'2-digit',second:'2-digit'}):'';}
function seekReplay(page){if(replayPage&&!replayLoading)readSavedPage(Number(page)*replayPage.limit);}
function jumpLastContact(){if(replayPage?.lastContact>=0)readSavedPage(-2);}
function readSavedPage(start){
 if(!replay||replayLoading)return;
 replayLoading=true;$('details').textContent='Loading saved measurements…';
 $('replay-older').disabled=$('replay-newer').disabled=$('replay-contact').disabled=$('replay-timeline').disabled=true;syncActions();
 Android.readSaved(++savedRequest,replay.name,start);
}
function stepSavedPage(direction){
 if(!replayPage||replayLoading)return;
 const {start,limit,count}=replayPage;
 const next=start+direction*limit;
 if(next>=0&&next<count)readSavedPage(next);
}
window.showSavedPage=(request,data)=>{
 if(request!==savedRequest||!replay)return;
 replayLoading=false;
 if(!data?.rows?.length){
  showWarning(data?'This test has no saved measurements.':'Could not open this saved test.');
  if(replayPage)replayDisplay();else exitReplay();
  return;
 }
 viewHistory=true;savedName=testSummary(replay);
 if(marker){map.removeLayer(marker);marker=null;}
 replayPage=data;
 const focus=data.focus>=data.start?data.rows[data.focus-data.start]:null;
 load(data.rows,focus?(focus.id??focus.time):null);drawSfResults(data.sfResults);replayDisplay();syncActions();$('status').textContent=savedName;
 $('link-status').classList.add('hidden');
};
function replayDisplay(){
 const {start,rows,count,limit,lastContact,lastContactTime,ended,focus}=replayPage;
 $('details').textContent=`Exchanges ${start+1}–${start+rows.length} of ${count}`;
 $('replay-older').disabled=start===0;$('replay-newer').disabled=start+rows.length>=count;
 const timeline=$('replay-timeline'),max=Math.max(0,Math.ceil(count/limit)-1);
 timeline.max=max;timeline.value=Math.floor(start/limit);timeline.disabled=max===0;
 $('replay-contact').disabled=!(lastContact>=0);
 $('replay-time').textContent=`${dateTime(rows[0]?.time)} – ${clockTime(rows[rows.length-1]?.time)}`;
 $('replay-summary').textContent=`${replay?.active?'In progress':ended||'End not recorded'} · ${lastContactTime?'Last contact '+dateTime(lastContactTime):'No recorded contact'}${focus>=0?(focusMarker?' · Selected':' · Selected · No position on map'):''}`;
 $('replay-controls').classList.remove('hidden');$('replay-summary').classList.remove('hidden');
}
function exportReplay(){if(replay&&!replayLoading)Android.save(replay.name);}
function tab(id){id=id||'overview';if(!['overview','settings','history'].includes(id))return;const changed=activeTab!==id;if(changed&&activeTab==='overview')overviewCamera={centre:map.getCenter(),zoom:map.getZoom()};if(changed&&replayLoading){if(!viewHistory)exitReplay();else{savedRequest++;replayLoading=false;replayDisplay();}}activeTab=id;['overview','settings','history'].forEach(k=>{$(k).classList.toggle('hidden',k!==id);$('tab-'+k).classList.toggle('active',k===id);$('tab-'+k).setAttribute('aria-selected',String(k===id))});syncActions();document.body.classList.toggle('measurement-page',id==='overview');if(changed){window.scrollTo(0,0);if(id==='overview'){map.invalidateSize({pan:false,animate:false});if(overviewCamera)map.setView(overviewCamera.centre,overviewCamera.zoom,{animate:false});if(typeof refreshMapNetwork==='function')refreshMapNetwork();}}if(activeTab==='history'){displaySavedTests(null,'Loading saved tests…');Android.listSaved(++savedRequest);}}
window.showSavedTests=(request,tests)=>{if(request===savedRequest&&activeTab==='history')displaySavedTests(tests,tests?'No saved tests':'Could not load saved tests');};
function displaySavedTests(tests,empty){
 const panel=$('history');panel.replaceChildren();
 if(viewHistory){const live=document.createElement('button');live.textContent='← Live map';live.onclick=showLive;panel.append(live);}
 if(!tests?.length){const p=document.createElement('p');p.textContent=empty;panel.append(p);return;}
 tests.forEach(t=>{
  const b=document.createElement('button');b.className='saved-test';
  const title=document.createElement('strong'),detail=document.createElement('span'),contact=document.createElement('span');
  title.textContent=testSummary(t);
  detail.textContent=t.count===0?'No measurements':`${t.count??'—'} exchanges · ${shortDuration(t.duration)}${t.protocolMode?` · ${testModeLabel(t)}`:''}`;
  const status=t.lastContactTime?`Last contact ${dateTime(t.lastContactTime)}`:t.count===0?'No map to open':'No recorded contact';
  contact.textContent=`${status}${t.ended&&t.ended!=='End not recorded'?' · '+t.ended:''}`;
  b.append(title,detail,contact);b.disabled=t.count===0;b.onclick=()=>requestSavedTest(t);panel.append(b);
 });
}
function openOfflineMaps(){tab('settings');$('maps').open=true;$('maps').scrollIntoView({block:'start'});}
try{const c=JSON.parse(localStorage.getItem('settings'));if(c){['kit','sf','power','interval'].forEach(k=>$(k).value=c[k]);$('frequency').value=c.frequency/1e6;$('sf-mode').value=c.sfMode||'fixed';$('sf-step').value=c.sfStep||10;$('link-loss').value=c.linkLoss||'continue';role=c.role}}catch(e){}updateRole(+(localStorage.getItem('chosenRole')??role));setMapFollow(follow);window.render=render;
