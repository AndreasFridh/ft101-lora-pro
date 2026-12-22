const vm=require('vm'),fs=require('fs'),assert=require('assert');const elements=new Map();let query='',selected=null,name='',preview=false,status={busy:false,message:'Ready',results:[]};
function el(id){if(!elements.has(id))elements.set(id,{value:'',textContent:'',disabled:false,children:[],addEventListener(){},blur(){},replaceChildren(){this.children=[]},append(b){this.children.push(b)}});return elements.get(id)}
const c={$:el,document:{createElement:()=>({})},Android:{dismissKeyboard(){},searchPlaces:q=>query=q,placeSearchStatus:()=>JSON.stringify(status)},onlineMap(){},placePin:p=>selected=p,resizeArea:p=>preview=p,Number,Math,JSON};
vm.createContext(c);vm.runInContext(fs.readFileSync('work/ft101-app/assets/search.js','utf8'),c);
el('place-query').value='Östersund';vm.runInContext('searchPlaces()',c);assert.equal(query,'Östersund');
status={busy:true,message:'Searching…',results:[]};vm.runInContext('refreshPlaceSearch()',c);assert(el('search-place').disabled);
status={busy:false,message:'Choose a result',results:[{name:'Östersund, Jämtland, Sweden',lat:63.18,lon:14.64}]};vm.runInContext('refreshPlaceSearch()',c);assert(!el('search-place').disabled);el('search-results').children[0].onclick();assert.equal(selected.lat,63.18);assert.equal(selected.lng,14.64);assert.equal(el('area-name').value,'Östersund');assert(preview);
selected=null;vm.runInContext('choosePlace({name:"bad",lat:90,lon:14})',c);assert.equal(selected,null);
status={busy:false,message:'No places found',results:[]};vm.runInContext('refreshPlaceSearch()',c);assert.equal(el('search-results').children.length,0);
console.log('Place search tests passed: Unicode query, busy/results state, result moves pin and previews rectangle, area name, invalid coordinates, empty result');
