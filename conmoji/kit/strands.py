"""Hair, brows and lashes as strands growing out of the head."""
from skin import *
from mathutils.bvhtree import BVHTree
from mathutils import Vector
from collections import defaultdict
class Surf:
    """The skin as something strands can stand on (world space, −y is the front)."""
    def __init__(s,V):
        fs=[f for f in range(len(L)) if MATS[M[f]] in('M_Face','M_BackHead')]; s.W=world(V); s.t=BVHTree.FromPolygons([tuple(p) for p in s.W[:NS]],[tuple(int(i) for i in FI[ST[f]:ST[f]+L[f]]) for f in fs if (FI[ST[f]:ST[f]+L[f]]<NS).all()])
    def near(s,p):
        q=np.empty_like(p); n=np.empty_like(p)
        for i,a in enumerate(p): l,m,_,_=s.t.find_nearest(Vector(a)); q[i]=l; n[i]=m
        return q,n
    def ray(s,o,d):
        l,m,_,_=s.t.ray_cast(Vector(o),Vector(d)); return (np.array(l),np.array(m)) if l is not None else (None,None)
def unit(v): return v/np.maximum(np.linalg.norm(v,axis=-1,keepdims=True),1e-9)
_adj=None
def rings(loop,k):
    """k edge rings outward from a closed loop of vertices."""
    global _adj
    if _adj is None:
        _adj=defaultdict(set)
        for f in range(9230):
            q=FI[ST[f]:ST[f]+L[f]]
            for a,b in zip(q,np.roll(q,-1)): _adj[int(a)].add(int(b)); _adj[int(b)].add(int(a))
    seen=set(loop); cur=list(loop); out=[cur]
    for _ in range(k):
        nx=[]; 
        for a in cur:
            for b in _adj[a]:
                if b not in seen: seen.add(b); nx.append(b)
        out.append(nx); cur=nx
    return out
def lid_loop(s):
    """Edge loop where the lashes stand, as ordered vertex ids, for one eye (s=+1: x>0)."""
    from collections import Counter
    C=Counter()
    for f in range(9230):
        q=FI[ST[f]:ST[f]+L[f]]
        for a,b in zip(q,np.roll(q,-1)): C[(min(a,b),max(a,b))]+=1
    e=[k for k,c in C.items() if c==1 and all(2.8<V0[i][1]<4.4 and 1.9<s*V0[i][0]<4.6 for i in k)]; R=rings(sorted({int(i) for k in e for i in k}),4); lm=[LM[i] for i in(range(42,48) if s>0 else range(36,42))]
    r=max(range(5),key=lambda i:sum(v in R[i] for v in lm)); ids=np.array(R[r]); c=V0[ids].mean(0); a=np.arctan2(V0[ids][:,1]-c[1],s*(V0[ids][:,0]-c[0])); return ids[np.argsort(a)],r
def lashes(V,s,mat,rng,look=1.,up=1.,dens=1.,shut=0.):
    """look: length factor, up: 1 feminine curl .. .5 plain"""
    ids,_=lid_loop(s); P=V[ids]; loop=closed(P,600); L0=closed(V0[ids],600); c=V0[ids].mean(0); out=[]          # which lid a lash belongs to is read off the open eye
    xi=s*(L0[:,0]-c[0]); inn,ou=xi.min(),xi.max(); u=(xi-inn)/(ou-inn)                   # 0 at the nose, 1 at the temple
    top=L0[:,1]>np.interp(xi,[inn,ou],[L0[np.argmin(xi),1],L0[np.argmax(xi),1]])
    if shut>.5:                                             # closed lids cross a little: the lashes stand on the line one sees
        xs=np.linspace(xi.min(),xi.max(),120); g=s*(loop[:,0]-c[0]); yz=[[np.interp(xs,np.sort(g[m]),loop[m][np.argsort(g[m]),j]) for j in(1,2)] for m in(top,~top)]; ym=np.maximum(yz[0][0],yz[1][0]); zm=np.maximum(yz[0][1],yz[1][1]); loop=loop.copy(); loop[:,1]=np.interp(g,xs,ym); loop[:,2]=np.interp(g,xs,zm)
    for T,n,ln in((True,int(210*dens),.74*look),(False,int(80*dens),.33*look))[:1 if shut>.5 else 2]:
        cand=np.flatnonzero((top==T)&(u>(.10 if T else .16))&(u<.985)); k=rng.choice(cand,n); p=loop[k]+rng.normal(0,.012,(n,3))+np.array([0,-.02*shut,.02*shut]); uu=u[k]
        L_=ln*(np.interp(uu,[0,.25,.6,.9,1],[.45,.80,1.0,1.0,.8]))*rng.uniform(.72,1.08,n)
        side=(uu-.42)*1.35+rng.normal(0,.10,n); t=np.linspace(0,1,9)[None,:,None]; f=np.stack([s*side*.8,(np.full(n,-.10 if T else -.62))+rng.normal(0,.08,n),np.ones(n)],1); f=unit(f); lift=np.array([0,1.-1.75*shut,0]) if T else np.array([0,-.35,0]); f=unit(f+np.array([0,-.55*shut if T else 0,0]))
        q=p[:,None]+f[:,None]*L_[:,None,None]*t*(1-.25*t)+lift*(L_[:,None,None]*(.74*up if T else .4)*t**2); out.append(q)
    q=np.concatenate(out); return strands('lash',world(q.reshape(-1,3)).reshape(q.shape),rng.uniform(.0052,.0075,len(q)),.12,mat,.15)
BROWS=dict(soft=dict(w=.36,arch=.0,dens=1.,len=.62),thick=dict(w=.47,arch=-.08,dens=1.3,len=.72),thin=dict(w=.22,arch=.18,dens=.75,len=.50))
def brow(V,surf,s,mat,rng,w=.36,arch=0.,dens=1.,ln=.62,rise=0.,tail=1.,messy=1.,tilt=0.):
    ids=[LM[i] for i in((22,23,24,25,26) if s>0 else (21,20,19,18,17))]; C=V[ids].copy(); C[:,1]+=np.array([-.12,-.05,.04,.02,-.10])-.36+np.array([0,.25,.9,.6,.1])*arch+rise+np.array([.5,.24,0,-.10,-.10])*tilt; C[0,0]-=s*.12*0
    t=np.array([0,.27,.55,.82,1.]); sx,sy,sz=[Spline(t,C[:,i]) for i in range(3)]; n=int(1500*dens); u=rng.beta(1.02,1.12,n)**.95; v=np.clip(rng.normal(0,.52,n),-1.25,1.25); wd=w*np.interp(u,[0,.06,.2,.5,.8,1],[.62,.90,1.0,.92,.66,.34]); fade=rng.random(n)<np.interp(u,[0,.10,.2,.9,1],[.16,.55,1,1,.5]); u,v,wd=u[fade],v[fade],wd[fade]; n=len(u)
    c=np.stack([sx(u*tail),sy(u*tail),sz(u*tail)],1); d=np.stack([sx(u*tail,1),sy(u*tail,1),sz(u*tail,1)],1); d=unit(d); up=np.array([0,1.,0]); nr=unit(up-(d@up)[:,None]*d); root=c+nr*(v*wd)[:,None]
    a=np.interp(u,[0,.10,.25,.5,.8,1],[84,66,44,24,8,2])*np.pi/180; a=a*(1-.34*(v>0)*v)-np.where(v>.25,(v-.25)*.42*np.interp(u,[0,.25,.5,1],[0,.5,1,1]),0)+rng.normal(0,.13*messy,n)
    dr=d*np.cos(a)[:,None]+nr*np.sin(a)[:,None]; L_=ln*np.interp(u,[0,.12,.5,.85,1],[.72,.95,1.05,.85,.62])*rng.uniform(.62,1.12,n); k=8; T=np.linspace(0,1,k); bend=-(a*.55)[:,None]*T[None]; 
    st=d[:,None]*np.cos(a[:,None]+bend)[...,None]+nr[:,None]*np.sin(a[:,None]+bend)[...,None]; q=root[:,None]+np.concatenate([np.zeros((n,1,3)),np.cumsum(st[:,1:]*(L_[:,None,None]/(k-1)),1)],1); W=world(q.reshape(-1,3)); p,nn=surf.near(W); lift=(.006+.050*np.sin(np.tile(T,n)*2.2)*np.repeat(rng.uniform(.4,1.2,n),k))[:,None]; W=p+nn*lift; return strands('brow',W.reshape(n,k,3),rng.uniform(.0032,.0056,n),.18,mat,.25)
