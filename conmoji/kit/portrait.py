"""blender -b --factory-startup -P portrait.py -- out.npz '{"b":1,...}' res spp   (one test portrait)"""
import sys,os,json,time; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__))); A=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else sys.argv[1:]
from studio import *
jobs=json.loads(A[0]); res,spp=int(A[1]),int(A[2]); od=A[3]; os.makedirs(od,exist_ok=True)
for name,P in jobs.items():
    t=time.time(); box=P.pop('box',None); person_scene(res=res,**P); t1=time.time(); c,a=shoot(res,spp,box); np.savez_compressed(f'{od}/{name}.npz',c=c.astype(np.float16),a=(a*65535).astype(np.uint16)); print(name,'build',round(t1-t,1),'render',round(shoot.t,1),flush=True)
open(f'{od}/done','w').write('ok')
