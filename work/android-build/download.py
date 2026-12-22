from pathlib import Path
import concurrent.futures, requests, zipfile, hashlib
root=Path(__file__).parent
urls={
 'build-tools.zip':'https://dl.google.com/android/repository/91936d4ee3ccc839f0addd53c9ebf087b1e39251.build-tools_r30.0.3-windows.zip',
 'platform.zip':'https://dl.google.com/android/repository/platform-31_r01.zip',
}
def get(item):
 name,url=item; out=root/name
 if not out.exists():
  with requests.get(url,stream=True,timeout=90) as r:
   r.raise_for_status()
   with out.open('wb') as f:
    for chunk in r.iter_content(1024*1024): f.write(chunk)
 target=root/name[:-4]
 if not target.exists():
  with zipfile.ZipFile(out) as z:z.extractall(target)
 print(name,out.stat().st_size,hashlib.sha256(out.read_bytes()).hexdigest(),flush=True)
with concurrent.futures.ThreadPoolExecutor() as e:list(e.map(get,urls.items()))
