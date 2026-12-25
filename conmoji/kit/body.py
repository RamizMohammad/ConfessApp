"""Shoulders and chest from the MakeHuman base body (CC0), arms lowered, fitted under the scanned head. World space, cm."""
from builds import *
from strands import *
import json
D=HERE+'/ext/makehuman/data/'; T_=D+'targets/macrodetails/'
def _load():
    p=HERE+'/cache/mh.npz'
    if os.path.exists(p): return dict(np.load(p,allow_pickle=True))
    v=[];f=[];g=[];cur=''
    for l in open(D+'3dobjs/base.obj'):
        if l.startswith('v '): v.append(l.split()[1:4])
        elif l.startswith('g '): cur=l.split()[1]
        elif l.startswith('f '): f.append([int(x.split('/')[0])-1 for x in l.split()[1:]]); g.append(cur)
    r=dict(v=np.array(v,float),f=np.array([q if len(q)==4 else q+[q[2]] for q in f]),g=np.array(g)); np.savez_compressed(p,**r); return r
MH=_load()
def tgt(p):
    o=np.zeros_like(MH['v'])
    for l in open(p):
        if l[0]!='#' and l.strip(): a=l.split(); o[int(a[0])]=[float(x) for x in a[1:4]]
    return o
def joint(V,n): return V[np.unique(MH['f'][MH['g']==f'joint-{n}'])].mean(0)
_w=None
def weights():
    global _w
    if _w is None: _w=json.load(open(D+'rigs/default_weights.mhw'))['weights']
    return _w
def rot(axis,a):
    from scipy.spatial.transform import Rotation as R; return R.from_rotvec(np.asarray(axis,float)*a).as_matrix()
def mhbody(b,arm=44.):
    """b: 0 neutral 1 feminine 2 masculine → vertices in MakeHuman units, arms down"""
    V=MH['v'].copy(); sx=[('female',.5),('male',.5)] if b==0 else [('female' if b==1 else 'male',1.)]
    for s,w in sx:
        V+=w*tgt(T_+f'universal-{s}-young-averagemuscle-averageweight.target')
        for e in('caucasian','asian','african'): V+=w/3*tgt(T_+f'{e}-{s}-young.target')
    for s,sg in(('L',1),('R',-1)):
        W=weights(); j=joint(V,f'{s.lower()}-shoulder'); w=np.zeros(len(V))
        for k,x in W.items():
            if k.endswith('.'+s) and k.split('.')[0].rstrip('0123456789-') in('upperarm','lowerarm','wrist','metacarpal','finger') or (k.endswith('.'+s) and k.startswith(('finger','metacarpal'))): 
                for i,q in x: w[int(i)]+=q
        w=np.clip(w,0,1); R=rot([0,0,1],-sg*math.radians(arm)); V=V+w[:,None]*(((V-j)@R.T+j)-V)
        w2=np.zeros(len(V))
        for k in('clavicle.'+s,'shoulder01.'+s):
            for i,q in W.get(k,[]): w2[int(i)]+=q
        jc=joint(V,f'{s.lower()}-clavicle'); R=rot([0,0,1],-sg*math.radians(5)); V=V+np.clip(w2+w,0,1)[:,None]*(((V-jc)@R.T+jc)-V)
    return V
def fitted(b):
    """MakeHuman body scaled and moved so its eyes and chin meet the scanned head's"""
    V=mhbody(b); el,er=V[np.unique(MH['f'][MH['g']=='helper-l-eye'])].mean(0),V[np.unique(MH['f'][MH['g']=='helper-r-eye'])].mean(0); k=6.19/abs(el[0]-er[0]); k={0:9.7,1:9.55,2:9.9}[b]; e=(el+er)/2; H=np.array([0,3.6,7.87]); V=(V-e)*k+H; return V
if __name__=='__main__':
    for b in(1,2):
        V=fitted(b); body=np.unique(MH['f'][MH['g']=='body']); q=V[body]; print(b,'height',np.ptp(q[:,1]).round(1),'top',q[:,1].max().round(1),'shoulder joint',joint(V,'l-shoulder').round(1),'neck',joint(V,'neck').round(1)); m=(q[:,1]>-24)&(q[:,1]<-15); print(' half width at the shoulders',np.abs(q[m,0]).max().round(1))
        for y in(-6,-8,-10,-12): s=q[np.abs(q[:,1]-y)<.8]; print('  y',y,'halfwidth',np.abs(s[:,0]).max().round(1),'z',s[:,2].min().round(1),s[:,2].max().round(1),end=';')
        print()
    P=V0[:NS]
    for y in(-6,-8,-10,-12): s=P[np.abs(P[:,1]-y)<.8]; print('  scan y',y,'halfwidth',np.abs(s[:,0]).max().round(1),'z',s[:,2].min().round(1),s[:,2].max().round(1),end=';')
