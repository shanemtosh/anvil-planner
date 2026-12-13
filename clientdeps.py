"""Pinned Minecraft client compile dependency."""
import json, hashlib, subprocess
from pathlib import Path
root = Path(__file__).resolve().parent/'build'/'client'
root.mkdir(exist_ok=True,parents=True)
def fetch(p,entry):
    p.parent.mkdir(exist_ok=True,parents=True)
    if not p.exists() or hashlib.sha1(p.read_bytes()).hexdigest()!=entry['sha1']:
        subprocess.run(['curl','-fsSL','--retry','2',entry['url'],'-o',str(p)],check=True)
        if hashlib.sha1(p.read_bytes()).hexdigest()!=entry['sha1']: raise ValueError(str(p))
    return p
sha='3a6156214e8e872d28b5b9e8a0ec6d668db7508c'
m=json.loads(fetch(root/'mc.json',{'url':'https://piston-meta.mojang.com/v1/packages/'+sha+'/26.4.json','sha1':sha}).read_text())
fetch(root/'client.jar',m['downloads']['client'])
