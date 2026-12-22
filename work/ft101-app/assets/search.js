let lastSearchStatus='';

function searchPlaces(){const query=$('place-query').value.trim();if(query.length<2||query.length>160){$('search-status').textContent='Place search must contain 2–160 characters.';if(typeof showWarning==='function')showWarning($('search-status').textContent);return;}$('place-query').blur();Android.dismissKeyboard();Android.searchPlaces(query);lastSearchStatus='';refreshPlaceSearch();}

function refreshPlaceSearch(){if(!Android.placeSearchStatus)return;const raw=Android.placeSearchStatus();if(raw===lastSearchStatus)return;lastSearchStatus=raw;const s=JSON.parse(raw);$('search-place').disabled=!!s.busy;$('search-place').textContent=s.busy?'Searching…':'Search';$('search-status').textContent=s.message;if(s.warning&&typeof showWarning==='function')showWarning(s.warning);const list=$('search-results');list.replaceChildren();(s.results||[]).forEach(p=>{const b=document.createElement('button');b.textContent=p.name;b.onclick=()=>choosePlace(p);list.append(b)});}

function choosePlace(p){const lat=+p.lat,lon=+p.lon;if(!Number.isFinite(lat)||!Number.isFinite(lon)||Math.abs(lat)>80||Math.abs(lon)>180){$('search-status').textContent='Offline maps support latitude −80° to 80° and longitude −180° to 180°.';if(typeof showWarning==='function')showWarning($('search-status').textContent);return;}onlineMap();placePin({lat,lng:lon});$('area-name').value=p.name.split(',')[0].trim().substring(0,50);$('search-status').textContent='Pin placed: '+p.name;resizeArea(true);}

$('place-query').addEventListener('keydown',e=>{if(e.key==='Enter'){e.preventDefault();searchPlaces()}});

refreshPlaceSearch();
