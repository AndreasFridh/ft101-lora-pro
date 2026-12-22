// Natural Earth 1:10 million overview; never substitute it for street detail.
const swedenData=window.SWEDEN_OVERVIEW;
let swedenBase=null;
const overviewMaxZoom=10;
function bundledMapContains(p){return !!swedenData&&p.lat>=swedenData.bounds[0]&&p.lat<=swedenData.bounds[2]&&p.lng>=swedenData.bounds[1]&&p.lng<=swedenData.bounds[3];}
function bundledMapVisible(p){return bundledMapContains(p)&&map.getZoom()<=overviewMaxZoom;}
if(swedenData){
 map.createPane('swedenBase');map.getPane('swedenBase').style.zIndex=150;map.getPane('swedenBase').style.pointerEvents='none';
 const renderer=L.canvas({pane:'swedenBase',padding:.15});swedenBase=L.layerGroup().addTo(map);
 const bounds=swedenData.bounds;
 L.rectangle([[bounds[0],bounds[1]],[bounds[2],bounds[3]]],{pane:'swedenBase',renderer,stroke:false,fillColor:'#d4e6ef',fillOpacity:1,interactive:false,attribution:'Overview: Natural Earth (public domain)'}).addTo(swedenBase);
 for(const kind of ['land','water','road'])L.geoJSON(swedenData.features.filter(f=>f.properties.kind===kind),{pane:'swedenBase',renderer,interactive:false,style:f=>kind==='land'?{stroke:true,color:'#9eaca0',weight:.8,fillColor:f.properties.country==='SWE'?'#e7eedb':'#edf0e7',fillOpacity:1}:kind==='water'?{stroke:false,fillColor:'#d4e6ef',fillOpacity:1}:{color:'#d29964',weight:1.5,opacity:.9}}).addTo(swedenBase);
 const names=L.layerGroup().addTo(swedenBase),towns=swedenData.features.filter(f=>f.properties.kind==='town');
 const escape=text=>String(text).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 function labels(){names.clearLayers();const zoom=map.getZoom();if(zoom>overviewMaxZoom){if(map.hasLayer(swedenBase))map.removeLayer(swedenBase);return;}if(!map.hasLayer(swedenBase))swedenBase.addTo(map);for(const f of towns){if(zoom<f.properties.minZoom)continue;const p=[f.geometry.coordinates[1],f.geometry.coordinates[0]];
  L.circleMarker(p,{pane:'swedenBase',renderer,radius:2,color:'#536765',weight:1,fillColor:'#536765',fillOpacity:1,interactive:false}).addTo(names);
  L.marker(p,{pane:'swedenBase',interactive:false,icon:L.divIcon({className:'sweden-town',html:escape(f.properties.name),iconSize:[140,20],iconAnchor:[-5,10]})}).addTo(names);
 }}
 map.on('zoomend',labels);labels();
}
