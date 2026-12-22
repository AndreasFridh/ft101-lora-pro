const strength=rssi=>rssi==null||!Number.isFinite(+rssi)?null:Math.max(0,Math.min(100,(+rssi+125)/60*100));
function readingState(p,rx){
 if(!p)return 'waiting';
 if(p.radioFresh===false)return 'unknown';
 if(rx?p.rxReceived:p.txReplyConfirmed)return 'received';
 if(!p.complete)return 'waiting';
 if(Number(p.role)===1&&p.txSent===false)return 'unsent';
 return 'missed';
}
function signal(p,rx){
 if(readingState(p,rx)!=='received')return null;
 const key=rx?'rxRssi':'txReplyRssi';
 if(p[key]!=null&&Number.isFinite(+p[key])&&+p[key]>=-150&&+p[key]<=0)return +p[key];
 if(p.signalSource==='firmware_average'||p.signalSource==='individual_packet')return null;
 const legacy=(Number(p.role)===1)===rx?p.masterRssi:p.slaveRssi;
 return legacy!=null&&Number.isFinite(+legacy)&&+legacy<0?+legacy:null;
}
function signalSnr(p,rx){
 if(signal(p,rx)==null)return null;
 const key=rx?'rxSnr':'txReplySnr';
 if(p[key]!=null&&Number.isFinite(+p[key]))return +p[key];
 return (Number(p.role)===1)===rx?p.masterSnr:p.slaveSnr;
}
const stateText={received:'Received',missed:'Missed',unsent:'Not transmitted',unknown:'Radio unavailable',waiting:'Waiting'};
const signalText=(p,rx)=>{const dbm=signal(p,rx),state=readingState(p,rx);return dbm!=null?dbm+' dBm':state==='received'?'Received · no RSSI':stateText[state];};
function pointStrength(p,rx){return p?.gpsFresh?displayStrength(p,rx):null;}
function displayStrength(p,rx){
 const state=readingState(p,rx);return state==='received'?(strength(signal(p,rx))??100):state==='missed'?0:null;
}
const cardReadings={rx:null,tx:null},graphPoints=new Map();
function rememberCardReadings(p){
 if(!p||p.radioFresh===false)return;
 ['rx','tx'].forEach((id,i)=>{
  const state=readingState(p,i===0);
  if(state==='waiting'||state==='unknown')return;
  const previous=cardReadings[id];
  if(previous&&(p.time??0)<(previous.time??0))return;
  cardReadings[id]={...p};
 });
}
function signalCards(p,last=null){
 rememberCardReadings(last);rememberCardReadings(p);
 const individual=((p||last||{}).protocolMode||$('protocol-mode').value)==='andreas';
 $('rx-label').textContent=individual?'RX':'RX · avg';$('tx-label').textContent=individual?'Peer RX':'Peer RX · avg';
 ['rx','tx'].forEach((id,i)=>{
  const rx=i===0,reading=cardReadings[id],rssi=signal(reading,rx),snr=signalSnr(reading,rx);
  const state=p?.radioFresh===false?'unknown':readingState(reading,rx);
  const text=state==='received'&&rssi!=null?rssi+' dBm':'—';
  const note=state==='received'?(rssi==null?'Received · no RSSI':snr==null?'Received':snr+' dB SNR'):stateText[state];
  if($(id).textContent!==text)$(id).textContent=text;
  if($(id+'note').textContent!==note)$(id+'note').textContent=note;
  if($(id).style)$(id).style.color=state==='missed'?'#fa6771':state==='received'?'#2bd39e':'';
 });
}
let sfMarkup='';
function drawSfResults(stats=[]){
 $('sf-results').classList.toggle('hidden',!stats.length);
 let html=stats.length?'<table><tr><th>SF</th><th>RX</th><th>Peer RX</th><th>RSSI</th><th>SNR</th></tr>':'';
 stats.forEach(({total,rx,tx,rssi,snr},i)=>{html+=`<tr><td>${i+7}</td><td>${total?rx+'/'+total:'—'}</td><td>${total?tx+'/'+total:'—'}</td><td>${rssi!=null?rssi+' dBm':'—'}</td><td>${snr!=null?snr+' dB':'—'}</td></tr>`;});
 if(stats.length)html+='</table>';
 if(sfMarkup!==html){$('sf-table').innerHTML=html;sfMarkup=html;}
}
let graphFocus=null;
function graphRows(rows,focus=null){
 graphFocus=focus;graphPoints.clear();
 rows.forEach(p=>graphPoints.set(p.id??p.time,p));
 drawSignalGraph();
}
function drawSignalGraph(){
 const a=[...graphPoints.values()].sort((x,y)=>x.time-y.time).slice(-60);
 const vals=a.flatMap(p=>[signal(p,true),signal(p,false)]).filter(x=>x!=null);
 const hi=vals.length?Math.min(0,Math.ceil(Math.max(...vals)/10)*10):0;
 const lo=vals.length?Math.min(hi-20,Math.floor(Math.min(...vals)/10)*10):-120;
 const left=48,right=514,top=14,bottom=108,width=right-left;
 let markup='';
 [0,1/3,2/3,1].forEach(frac=>{
  const y=top+(bottom-top)*frac;
  markup+=`<line x1="${left}" x2="${right}" y1="${y}" y2="${y}" stroke="#365164"/><text x="0" y="${y+4}" fill="#b8cbdb" font-size="12">${Math.round(hi-(hi-lo)*frac)}</text>`;
 });
 const x=i=>left+(a.length<=1?width/2:i/(a.length-1)*width),y=v=>bottom-(v-lo)/(hi-lo)*(bottom-top);
 const selected=graphFocus==null?-1:a.findIndex(p=>(p.id??p.time)===graphFocus);
 if(selected>=0)markup+=`<line x1="${x(selected)}" x2="${x(selected)}" y1="${top}" y2="131" stroke="#d7e7f4" stroke-dasharray="3 3"><title>Last received packet</title></line>`;
 [true,false].forEach(rx=>{
  let path='';const color=rx?'#2bd39e':'#f3c455';
  const flush=()=>{if(path)markup+=`<path d="${path}" stroke="${color}" fill="none" stroke-width="2"/>`;path='';};
  a.forEach((p,i)=>{
   const r=signal(p,rx),state=readingState(p,rx);
   if(i&&p.sf!==a[i-1].sf)flush();
   if(r==null){
    flush();const notch=rx?119:128;
    if(state==='missed')markup+=`<path d="M${x(i)-2},${notch-2}l4,4m-4,0l4,-4" stroke="${color}"><title>${rx?'RX':'Peer RX'} missed${sfPointText(p)}</title></path>`;
    if(state==='unsent')markup+=`<circle cx="${x(i)}" cy="${notch}" r="1.5" fill="#a2b2c0"><title>Not transmitted</title></circle>`;
    return;
   }
   path+=(path?' L':'M')+x(i)+','+y(r);
   markup+=rx?`<circle cx="${x(i)}" cy="${y(r)}" r="2" fill="${color}"><title>RX ${r} dBm${sfPointText(p)}</title></circle>`:
    `<rect x="${x(i)-1.8}" y="${y(r)-1.8}" width="3.6" height="3.6" fill="${color}"><title>Peer RX ${r} dBm${sfPointText(p)}</title></rect>`;
  });flush();
 });
 if(a.length)markup+=`<text x="${left}" y="151" fill="#b8cbdb" font-size="12">${new Date(a[0].time).toLocaleTimeString('en-GB')}</text><text x="${right}" y="151" text-anchor="end" fill="#b8cbdb" font-size="12">${new Date(a[a.length-1].time).toLocaleTimeString('en-GB')}</text>`;
 $('signal-plot').innerHTML=markup;
 const samples=a.filter(p=>p.complete).map(p=>readingState(p,true));
 const received=samples.filter(s=>s==='received').length,measured=received+samples.filter(s=>s==='missed').length;
 $('signal-count').textContent=measured?`${received}/${measured} RX · ${Math.round(100*received/measured)}%`:a.length?`${a.length} exchanges`:'No samples';
 $('signal-count').setAttribute?.('aria-label','Delivery within the graph window: '+$('signal-count').textContent);
}
function recordSignal(p,redraw=true){
 if(!p||p.id==null&&p.time==null)return;
 rememberCardReadings(p);graphPoints.set(p.id??p.time,{...p});
 if(graphPoints.size>60){
  let oldest=null;for(const item of graphPoints.entries())if(oldest==null||item[1].time<oldest[1].time)oldest=item;
  graphPoints.delete(oldest[0]);
 }
 if(redraw)drawSignalGraph();
}
function clearSignals(){
 cardReadings.rx=null;cardReadings.tx=null;graphPoints.clear();graphFocus=null;drawSfResults();drawSignalGraph();signalCards(null);
}
function showProtocolStatus(message){$('protocol-status').textContent=message;$('status').textContent=message;}
function selectProtocol(){if(typeof peerTrackControls==='function'&&!viewHistory)peerTrackControls(role);localStorage.setItem('protocolMode',$('protocol-mode').value);$('protocol-status').textContent='';$('start').disabled=false;selectSfMode();$('sf-info').textContent=$('protocol-mode').value==='andreas'?'44-byte packets · BW 125 kHz · CR 4/5':'Stock packets · BW 125 kHz · CR 4/5';}
try{$('protocol-mode').value=localStorage.getItem('protocolMode')||'milesight'}catch(e){}selectProtocol();drawSignalGraph();
