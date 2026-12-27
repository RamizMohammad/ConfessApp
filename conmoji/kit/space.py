"""Distance to the skin on a grid, so thousands of strands can be kept off the head at once."""
from strands import *
class Field:
    def __init__(s,V,key,body=None,h=.35):
        p=f'{HERE}/cache/sdf_{key}.npz'; os.makedirs(HERE+'/cache',exist_ok=True); s.h=h; s.o=np.array([-17.,-17.,-26.]); s.n=np.array([98,98,126])
        if os.path.exists(p): s.d=np.load(p)['d'].astype(np.float32)/200
        else:
            su=Surf(V); g=np.stack(np.meshgrid(*[s.o[i]+h*np.arange(s.n[i]) for i in range(3)],indexing='ij'),-1).reshape(-1,3); d=np.empty(len(g),np.float32); f=su.t.find_nearest
            for i,q in enumerate(g):
                l,m,_,r=f(Vector(q)); v=Vector(q)-l; d[i]=r if v.dot(m)>=0 else -r
            s.d=d.reshape(s.n); np.savez_compressed(p,d=np.round(np.clip(s.d,-20,20)*200).astype(np.int16))
        if body is not None: s.d=np.minimum(s.d,body(s))
        s.g=np.stack(np.gradient(blur(s.d,1.0),h),0)
    def _c(s,p): return ((p-s.o)/s.h).T
    def dist(s,p): return sample(s.d,s._c(p))
    def norm(s,p): c=s._c(p); return unit(np.stack([sample(s.g[i],c) for i in range(3)],1))
def spoints(V,n,rng,keep):
    """n random points on the skin where keep(points, canonical points) says how dense (0…1). World space + normals."""
    fs=[f for f in range(len(L)) if MATS[M[f]] in('M_Face','M_BackHead')]; T=[]
    for f in fs:
        q=FI[ST[f]:ST[f]+L[f]]
        if (q>=NS).any(): continue
        T.append(q[[0,1,2]]); 
        if L[f]==4: T.append(q[[0,2,3]])
    T=np.array(T); W=world(V); C=world(V0); a,b,c=W[T[:,0]],W[T[:,1]],W[T[:,2]]; nr=np.cross(b-a,c-a); ar=np.linalg.norm(nr,axis=1)/2; mid=C[T].mean(1); k0=keep(mid); ok=k0>0; pr=ar*ok; pr/=pr.sum(); k=rng.choice(len(T),int(n*1.0/max(.15,(k0[ok]*ar[ok]).sum()/ar[ok].sum())),p=pr); u=np.sqrt(rng.random(len(k))); v=rng.random(len(k)); w=np.stack([1-u,u*(1-v),u*v],1)[...,None]; P=(np.stack([a[k],b[k],c[k]],1)*w).sum(1); Q=(np.stack([C[T[k,0]],C[T[k,1]],C[T[k,2]]],1)*w).sum(1); q=rng.random(len(k))<keep(Q); P,Q,N_=P[q],Q[q],unit(nr[k][q]); 
    vn=np.zeros_like(W); 
    for i in range(3): np.add.at(vn,T[:,i],nr)
    vn=unit(vn); Nn=unit((np.stack([vn[T[k,0]],vn[T[k,1]],vn[T[k,2]]],1)*w).sum(1))[q]; return P,Nn,Q
def dressed(b,off=1.0):
    """Head and neck from the scan, shoulders from the body in its clothes: what long hair falls on."""
    p=f'{HERE}/cache/dressed_{b}.npz'; F=Field(shape(),'mean')
    if os.path.exists(p): F.d=np.load(p)['d'].astype(np.float32)/200
    else:
        from body import fitted,MH; V=world(fitted(b)); f=MH['f'][MH['g']=='body']; t=BVHTree.FromPolygons([tuple(q) for q in V],[tuple(int(i) for i in q) for q in f]); g=np.stack(np.meshgrid(*[F.o[i]+F.h*np.arange(F.n[i]) for i in range(3)],indexing='ij'),-1).reshape(-1,3); d=np.full(len(g),50.,np.float32)
        for i in np.flatnonzero(g[:,2]<-4):
            q=Vector(g[i]); l,m,_,r=t.find_nearest(q); d[i]=r if (q-l).dot(m)>=0 else -r
        z=g[:,2].reshape(F.n); d=d.reshape(F.n)-off; d=np.where(z<-9.5,d,np.where(z<-7,np.minimum(d+3*(z+9.5),50),50)); h=np.where(z<-11.5,50.,F.d); F.d=np.minimum(h,d).astype(np.float32); np.savez_compressed(p,d=np.round(np.clip(F.d,-20,20)*200).astype(np.int16))
    F.g=np.stack(np.gradient(blur(F.d,1.0),F.h),0); return F
C0=np.array([0,-.5,4.5])                                   # middle of the skull, world space (x, −z, y)
def angles(P):
    d=P-C0; return np.degrees(np.arctan2(d[:,0],-d[:,1])),np.degrees(np.arctan2(d[:,2],np.hypot(d[:,0],d[:,1])))
LINES=dict(                                               # hairline: (azimuth from the front, lowest elevation with hair)
    fem=[(0,39.2),(5,40.),(12,41.5),(28,40),(42,33),(50,22),(56,12),(61,-2),(66,-15),(70,-16),(74,8),(90,12),(104,6),(113,-14),(130,-36),(160,-48),(180,-49)],
    low=[(0,34.5),(8,34.8),(16,34.8),(26,33),(36,28.5),(44,23),(50,17),(55,9),(61,-2),(66,-15),(70,-16),(74,8),(90,12),(104,6),(113,-14),(130,-36),(160,-48),(180,-49)],      # under a middle parting: a soft round hairline
    masc=[(0,42),(12,43),(26,46),(36,45),(44,34),(50,22),(55,10),(60,-6),(65,-24),(71,-25),(75,6),(90,12),(104,6),(113,-14),(130,-36),(160,-46),(180,-47)])
def scalp(line='fem',soft=3.2,rough=1.6,seed=0,shift=0.):
    pts=np.array(LINES[line],float); r=np.random.default_rng(seed); ph=r.uniform(0,6.28,(6,)); fr=np.array([3,7,13,22,37,51])
    def keep(Q):
        az,el=angles(Q); a=np.abs(az); lo=np.interp(a,pts[:,0],pts[:,1])+shift; t=np.radians(az)[:,None]*fr+ph; wob=(np.sin(t)*[.5,.45,.4,.35,.3,.25]).sum(1)*rough; return ss(-soft*.35,soft,el-lo-wob)
    return keep
def grow(P,Nn,F,comb,length,k=18,vol=None,lift=.8,grav=0.,stiff=.55,free=None,smooth=2,seed=0):
    """Strands from roots P. comb(p,t,i)->direction wanted; vol(t)->(n,) height above the skin; grav pulls down once the hair hangs."""
    n=len(P); st=(length/(k-1))[:,None]; q=np.empty((n,k,3)); q[:,0]=P; d=unit(Nn*lift+comb(P,0.,0)*(1.05-lift)); p=P.copy()
    for i in range(1,k):
        t=i/(k-1); w=comb(p,t,i); nn=F.norm(p); sd=F.dist(p); near=np.clip(1-sd/3.2,0,1)[:,None]; w=w-nn*(np.minimum((w*nn).sum(1),0))[:,None]*near      # never into the head
        g=np.array([0,0,-1.])*np.asarray(grav if np.isscalar(grav) else grav(p,t)).reshape(-1,1); d=unit(d*stiff+unit(w)*(1-stiff)+g*(1-stiff)); p=p+d*st; sd=F.dist(p); nn=F.norm(p); lo=vol(t) if vol else np.full(n,.05); hug=np.ones(n) if free is None else free(p,t); e=lo-sd; mv=np.where(e>0,e,e*hug*.55); p=p+nn*mv[:,None]; d=unit(p-q[:,i-1]); q[:,i]=p
    for _ in range(smooth): q[:,1:-1]=.25*q[:,:-2]+.5*q[:,1:-1]+.25*q[:,2:]
    return q
def clump(q,m,rng,amt=.75,start=.25,pw=1.2,twist=0.,P=None):
    """Strands drift towards one of m neighbours along their length, like wet or oily hair."""
    n,k,_=q.shape; c=rng.choice(n,min(m,n),replace=False); R=q[:,0] if P is None else P; _,i=cKDTree(R[c]).query(R); t=np.linspace(0,1,k); w=(amt*np.clip((t-start*.4)/(1-start*.4),0,1)**pw)[None,:,None]*rng.uniform(.75,1.1,(n,1,1)); return q+(q[c][i]-q)*np.clip(w,0,.97),i
def wisps(q,rng,amt=.06,fr=2.2,share=.06,far=.5):
    """A little frizz on every strand and a few that go their own way."""
    n,k,_=q.shape; t=np.linspace(0,1,k)[None,:,None]; ph=rng.uniform(0,6.28,(n,1,3)); f=rng.uniform(.6,1.4,(n,1,3))*fr*6.28; o=np.sin(t*f+ph)+.5*np.sin(t*f*2.3+ph*1.7); q=q+o*amt*np.minimum(t*3,1); w=rng.random(n)<share; dr=unit(rng.normal(0,1,(n,1,3))); q[w]=q[w]+(dr*far*t**1.5*rng.uniform(.3,1.,(n,1,1)))[w]; return q
def keepoff(q,F,gap=.04):
    n,k,_=q.shape; p=q[:,1:].reshape(-1,3); d=F.dist(p); m=d<gap; p[m]+=F.norm(p[m])*(gap-d[m])[:,None]; q[:,1:]=p.reshape(n,k-1,3); return q
def flat(v,nn): return v-(v*nn).sum(1,keepdims=True)*nn
