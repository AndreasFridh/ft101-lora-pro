let seenWarningId='',nativeWarningText='';
function showWarning(message){$('warning-text').textContent=String(message);$('warning').classList.remove('hidden');}
function hideWarning(){$('warning').classList.add('hidden');}
function settingsErrors(c){const errors=[];
 if(!/^[a-zA-Z0-9]{6}$/.test(c.kit||''))errors.push('Kit ID must contain exactly 6 letters or digits.');
 if(!Number.isInteger(c.role)||c.role<0||c.role>1)errors.push('Select Master or Slave.');
 if(!Number.isInteger(c.sf)||c.sf<7||c.sf>12)errors.push('Spreading factor must be SF7–SF12.');
 if(!Number.isInteger(c.power)||c.power<0||c.power>7)errors.push('Transmit power must be one of the supported values: 2–16 dBm.');
 if(!Number.isFinite(c.frequency)||!Number.isInteger(c.frequency)||c.frequency<863000000||c.frequency>870000000)errors.push('Frequency must be 863–870 MHz, in whole Hz.');
 if(!Number.isInteger(c.interval)||c.interval<1||c.interval>3600)errors.push('Packet interval must be a whole number from 1 to 3600 seconds.');
 if(!['milesight','andreas'].includes(c.protocolMode))errors.push('Select a supported protocol.');
 const mode=c.sfMode||'fixed';if(!['fixed','sweep','adaptive'].includes(mode))errors.push('Select a supported SF test.');
 if(mode!=='fixed'&&c.protocolMode!=='andreas')errors.push('SF Sweep and Adaptive SF require Andreas Mode on both phones.');
 if(mode!=='fixed'&&(!Number.isInteger(c.sfStep)||c.sfStep<10||c.sfStep>120))errors.push('SF step must be a whole number from 10 to 120 seconds.');
 return errors;
}
function radioTimingWarning(c){const sf=c.sf,de=sf>=11?1:0,bytes=c.protocolMode==='andreas'?44:22;
 if((c.sfMode||'fixed')!=='fixed'){const period=sfPeriod(c);return period>(c.sfMode==='sweep'?60:45)*c.sfStep/10?`Airtime limit: ${period} s cycle.`:'';}
 const symbols=8+Math.max(0,Math.ceil((8*bytes-4*sf+28+16)/(4*(sf-2*de)))*5),roundTrip=2*(8+4.25+symbols)*Math.pow(2,sf)/125000;
 return c.interval<roundTrip?`At SF${sf}, a Ping/Pong exchange needs about ${roundTrip.toFixed(2)} seconds of radio airtime. The selected ${c.interval} s interval may miss packets.`:'';
}
function readSettings(){return {protocolMode:$('protocol-mode').value,kit:$('kit').value,role,sf:+$('sf').value,power:+$('power').value,frequency:+$('frequency').value*1e6,interval:+$('interval').value,sfMode:$('protocol-mode').value==='andreas'?$('sf-mode').value||'fixed':'fixed',sfStep:+$('sf-step').value,linkLoss:$('link-loss').value==='probe'?'probe':'continue'};}
function validateSettings(){const cfg=readSettings();$('sf-cycle').textContent=Number.isInteger(cfg.sfStep)&&cfg.sfStep>=10&&cfg.sfStep<=120?`${sfPeriod(cfg)} s cycle`:'';const errors=settingsErrors(cfg);if(errors.length)showWarning(errors.join('\n'));return !errors.length;}
function sfAirtime(sf){const de=sf>=11?1:0,symbols=8+Math.max(0,Math.ceil((8*44-4*sf+28+16)/(4*(sf-2*de)))*5);return (8+4.25+symbols)*2**sf/125000;}
function sfPeriod(c){const f=c.frequency,duty=f>=869462500&&f<=869587500?.1:f>=865062500&&f<=868537500||f>=869762500&&f<=869937500?.01:.001;const air=c.sfMode==='sweep'?[7,8,9,10,11,12].reduce((s,sf)=>s+sfAirtime(sf),0):2*sfAirtime(12),cycles=Math.floor(3600*duty/air);return Math.max((c.sfMode==='sweep'?6:2)*c.sfStep,cycles>0?Math.ceil(3600/cycles)+2:Math.ceil(air/duty)+3);}
function showLossOptions(r=role){$('link-loss-field').classList.toggle('hidden',Number(r)!==1||$('protocol-mode').value!=='andreas'||($('sf-mode').value||'fixed')==='fixed');}
function selectSfMode(){const andreas=$('protocol-mode').value==='andreas',dynamic=andreas&&($('sf-mode').value||'fixed')!=='fixed';$('sf-test-field').classList.toggle('hidden',!andreas);$('sf-fixed-field').classList.toggle('hidden',dynamic);$('packet-interval-field').classList.toggle('hidden',dynamic);$('sf-step-field').classList.toggle('hidden',!dynamic);const cfg=readSettings();$('sf-cycle').textContent=dynamic&&Number.isInteger(cfg.sfStep)&&cfg.sfStep>=10&&cfg.sfStep<=120?`${sfPeriod(cfg)} s cycle`:'';showLossOptions();if(andreas)localStorage.setItem('sfMode',$('sf-mode').value||'fixed');}
function sfPointText(p){return p.sf!=null?` · SF${p.sf}`:'';}
