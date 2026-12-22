"""Build the bundled Natural Earth Sweden overview. Requires requests, pyshp, shapely."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import argparse,hashlib,io,json,zipfile
import requests,shapefile
from shapely.geometry import shape,mapping,box
from shapely import make_valid

repo=Path(__file__).parents[2]
parser=argparse.ArgumentParser()
parser.add_argument('--cache',type=Path,default=repo/'outputs/natural-earth')
args=parser.parse_args();args.cache.mkdir(parents=True,exist_ok=True)
datasets={name:f'https://naciscdn.org/naturalearth/10m/{category}/{name}.zip' for name,category in [('ne_10m_admin_0_countries','cultural'),('ne_10m_roads','cultural'),('ne_10m_populated_places','cultural'),('ne_10m_lakes','physical')]}
def download(item):
 name,url=item;path=args.cache/(name+'.zip')
 if not path.exists():
  response=requests.get(url,timeout=120);response.raise_for_status();path.write_bytes(response.content)
 with zipfile.ZipFile(path) as z:assert z.testzip() is None
 return name,{'url':url,'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}
with ThreadPoolExecutor(max_workers=4) as pool:provenance=dict(pool.map(download,datasets.items()))
viewport=box(8,54,28,71);features=[];counts={}
def rounded(value):
 if isinstance(value,(tuple,list)):return [rounded(x) for x in value]
 return round(value,5) if isinstance(value,float) else value
def add(geometry,kind,properties):
 if geometry.is_empty:return
 g=mapping(geometry);g['coordinates']=rounded(g['coordinates'])
 features.append({'type':'Feature','properties':{'kind':kind,**properties},'geometry':g})
 counts[kind]=counts.get(kind,0)+1
for dataset in datasets:
 with zipfile.ZipFile(args.cache/(dataset+'.zip')) as z:
  files={ext:next(n for n in z.namelist() if n.endswith('.'+ext)) for ext in ['shp','shx','dbf']}
  reader=shapefile.Reader(**{ext:io.BytesIO(z.read(name)) for ext,name in files.items()})
  for record in reader.iterShapeRecords():
   attrs=record.record.as_dict();raw=record.shape
   if hasattr(raw,'bbox') and not box(*raw.bbox).intersects(viewport):continue
   if dataset=='ne_10m_admin_0_countries':
    if attrs.get('ADM0_A3') not in ['SWE','NOR','FIN','DNK','EST','LVA','LTU','POL','DEU','RUS']:continue
    geometry=make_valid(shape(raw.__geo_interface__)).intersection(viewport).simplify(.001,preserve_topology=True)
    add(geometry,'land',{'name':attrs.get('NAME_EN') or attrs.get('NAME'),'country':attrs.get('ADM0_A3')})
   elif dataset=='ne_10m_roads':
    geometry=shape(raw.__geo_interface__).intersection(viewport).simplify(.001,preserve_topology=True)
    add(geometry,'road',{'class':attrs.get('type','Road')})
   elif dataset=='ne_10m_lakes':
    geometry=make_valid(shape(raw.__geo_interface__)).intersection(viewport).simplify(.001,preserve_topology=True)
    add(geometry,'water',{'name':attrs.get('name','')})
   else:
    geometry=shape(raw.__geo_interface__)
    if not viewport.contains(geometry):continue
    if attrs.get('ADM0_A3')!='SWE' and attrs.get('SCALERANK',10)>4:continue
    population=attrs.get('POP_MAX',0) or 0
    add(geometry,'town',{'name':attrs.get('NAME',''),'population':population,'minZoom':5 if population>=400000 else 6 if population>=150000 else 7 if population>=40000 else 8 if population>=10000 else 9})
data={'type':'FeatureCollection','bounds':[54,8,71,28],'source':'Natural Earth 1:10m · public domain','features':features}
target=repo/'work/ft101-app/assets/sweden-overview.js'
target.write_text('// Natural Earth public-domain overview. Regenerate with tools/maps/build_sweden_overview.py.\nwindow.SWEDEN_OVERVIEW='+json.dumps(data,ensure_ascii=False,separators=(',',':'))+';\n',encoding='utf-8')
(repo/'docs/sweden-overview-sources.json').write_text(json.dumps({'terms':'https://www.naturalearthdata.com/about/terms-of-use/','datasets':provenance,'bounds':data['bounds'],'simplifyDegrees':.001,'featureCounts':counts},indent=2)+'\n',encoding='utf-8')
print(json.dumps({'bytes':target.stat().st_size,'features':counts,'source':'Natural Earth public domain'}))
