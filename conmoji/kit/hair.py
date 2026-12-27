"""Nineteen haircuts, grown strand by strand. Each takes (V, F, rng) — head, distance field, random numbers — and returns
{'front': [(paths, radius)…], 'back': […]}: what is drawn over the face, and what hangs behind head and neck."""
from space import *
def V3(*a): n=np.broadcast_shapes(*[np.shape(y) for y in a]); return np.stack([np.broadcast_to(np.asarray(x,float),n) for x in a],-1)
def sgn(x): return np.where(x>=0,1.,-1.)
def tex(P,s,seed):                                         # smooth random value per place on the head, about −1…1
    r=np.random.default_rng(seed); K=r.normal(0,1,(9,3))*s; ph=r.uniform(0,6.28,9); return np.sin(P@K.T+ph).sum(1)/3.2
def behind(Q,line,shift=0.):                               # degrees behind the hairline
    pts=np.array(LINES[line],float); az,el=angles(Q); return el-np.interp(np.abs(az),pts[:,0],pts[:,1])-shift
def nearest(P,c): return cKDTree(P[c]).query(P)[1]
def locks(P,m,rng,jit=.1): c=rng.choice(len(P),min(m,len(P)),replace=False); return c,cKDTree(P[c]).query(P+rng.normal(0,jit,P.shape))[1]
def clear_face(q,wide=6.4,low=-7.6,high=7.,extra=None):
    ax=np.abs(q[...,0]); m=((ax<wide*np.interp(q[...,2],[low,-3,2,high],[.62,.93,1.,.93]))&(q[...,1]<-5.2)&(q[...,2]<high)&(q[...,2]>low)).any(1)|((ax<4.4)&(q[...,1]<-3.)&(q[...,2]<low)&(q[...,2]>-14)).any(1); return ~m
def frame_of(T):                                           # two sideways directions along a path (n,k,3)
    A=unit(np.cross(T,np.array([0,-1.,.05]))); return A,np.cross(T,A)
def waves(q,P,rng,amt,length=7.,start=.12,seed=3,size=.42,tight=1.,depth=.75):
    n,k,_=q.shape; s=np.concatenate([np.zeros((n,1)),np.cumsum(np.linalg.norm(np.diff(q,axis=1),axis=2),1)],1); ph=tex(P,size,seed)*2.4+tex(P,1.3,seed+1)*.6*(2-min(2,tight))+rng.normal(0,.16/tight,n); fr=2*np.pi/length*(1+.16*tex(P,.7,seed+2)); T=unit(np.gradient(q,axis=1)); A,B=frame_of(T); a=amt*ss(start*s[:,-1:],start*s[:,-1:]+length*.8,s)*(1+.25*tex(P,1.,seed+3))[:,None]; w=s*fr[:,None]+ph[:,None]*2.; sg=sgn(P[:,0])[:,None]; return q+A*(a*np.sin(w)*sg)[...,None]+B*(a*depth*np.cos(w))[...,None]
def coil(q,i,m,rng,rad,turn,start=.0,own=.16,var=.25):
    """Curls: every lock i winds round its own middle line; rad cm wide, one turn every `turn` cm."""
    n,k,_=q.shape; s=np.concatenate([np.zeros((n,1)),np.cumsum(np.linalg.norm(np.diff(q,axis=1),axis=2),1)],1); ph=rng.uniform(0,6.28,m)[i]+rng.normal(0,own,n); r=(rad*rng.uniform(1-var,1+var,m))[i]; f=(2*np.pi/turn*rng.uniform(1-var*.6,1+var*.6,m))[i]*np.where(rng.random(m)<.5,1,-1)[i]; T=unit(np.gradient(q,axis=1)); A,B=frame_of(T); g=r[:,None]*np.clip((s-start)/(turn*.35),0,1); w=s*f[:,None]+ph[:,None]; return q+A*(g*(np.cos(w)-np.cos(ph)[:,None]*np.exp(-s/ .4)))[...,None]+B*(g*np.sin(w))[...,None]
def trim_at(q,z):
    """Scissors: every strand ends where it first drops below height z (one per strand)."""
    n,k,_=q.shape; z=np.broadcast_to(z,(n,)); b=q[...,2]<z[:,None]; b[:,0]=False; j=np.where(b.any(1),b.argmax(1),k-1); a=q[np.arange(n),np.maximum(j-1,0),2]; c=q[np.arange(n),j,2]; f=np.where(b.any(1),np.clip((a-z)/np.maximum(a-c,1e-4),0,1),1.); e=np.maximum(j-1+f,1.); u=np.linspace(0,1,k)[None]*e[:,None]; i=np.minimum(u.astype(int),k-2); w=(u-i)[...,None]; r=np.arange(n)[:,None]; return q[r,i]*(1-w)+q[r,i+1]*w
def hang(P,Nn,F,start,length,k=40,lift=.5,stiff=.80,settle=.22,pull=None,gap=None,g=1.):
    """Combed away from the parting, then it just falls: keeps its direction a little, slides on what it touches and hangs."""
    n=len(P); q=np.empty((n,k,3)); q[:,0]=P; st=(np.broadcast_to(length,(n,))/(k-1))[:,None]; d=unit(Nn*np.asarray(lift).reshape(-1,1)+start); p=P.copy(); gap=np.full(n,.08) if gap is None else gap; G=np.array([0,0,-1.])
    for i in range(1,k):
        t=i/(k-1); c=max(0.,1-t/settle); w=start*c+G*g*(1-.55*c)
        if pull is not None: w=w+pull(p,t,i)
        d=unit(d*stiff+unit(w)*(1-stiff)); p=p+d*st; sd=F.dist(p); lo=gap*min(1,i/2.5); m=sd<lo
        if m.any(): nn=F.norm(p[m]); p[m]+=nn*(lo[m]-sd[m])[:,None]; d[m]=unit(d[m]-nn*np.minimum((d[m]*nn).sum(1),0)[:,None])
        q[:,i]=p
    for _ in range(3): q[:,1:-1]=.25*q[:,:-2]+.5*q[:,1:-1]+.25*q[:,2:]
    return q
def drawn(P,Nn,F,T,k=26,gap=.3,lift=.35,lean=None):
    """Hair pulled tight over the skull to a tie: ends exactly at its own point T."""
    n=len(P); q=np.empty((n,k,3)); q[:,0]=P; p=P.copy(); gap=np.broadcast_to(gap,(n,)); d0=np.linalg.norm(T-P,axis=1)
    for i in range(1,k):
        m=k-i; v=(T-p)/m; far=np.linalg.norm(T-p,axis=1); L=np.linalg.norm(v,axis=1,keepdims=True); nn=F.norm(p); sd=F.dist(p); near=ss(1.6,.5,sd)*ss(.8,3.0,far); u=unit(v-(np.minimum((v*nn).sum(1),0)*near)[:,None]*nn+(lean(p,i/(k-1))*L if lean is not None else 0)); p=p+u*np.maximum(L,(far/m*1.04)[:,None]); sd=F.dist(p); lo=gap*min(1,i/3.)*ss(-.2,1.2,far); e=lo-sd; p=p+F.norm(p)*np.where(e>0,e,e*.35*near)[:,None]; q[:,i]=p
    q[:,-1]=T
    for _ in range(4): q[:,1:-1]=.25*q[:,:-2]+.5*q[:,1:-1]+.25*q[:,2:]
    return q
def rope(path,n,rng,r,twist=1.,k=None,fuzz=.08,flat=1.):
    """n strands lying in a twisted bundle of radius r (number or one per step) round a path (k,3)."""
    path=np.asarray(path,float); k=len(path); T=unit(np.gradient(path,axis=0))[None]; A,B=frame_of(T); a=rng.uniform(0,6.28,n)[:,None]; q=np.sqrt(rng.uniform(.15,1,n))[:,None]; s=np.r_[0,np.cumsum(np.linalg.norm(np.diff(path,axis=0),axis=1))][None]; R=np.broadcast_to(r,(k,))[None]; w=a+s*twist; o=A*(np.cos(w)*q*R)[...,None]+B*(np.sin(w)*q*R*flat)[...,None]; z=rng.normal(0,1,(n,1,3)); wob=np.sin(s[...,None]*rng.uniform(.8,2.2,(n,1,3))+z*3)*fuzz; return path[None]+o+wob
def plait(path,n,rng,width=1.25,step=2.6,r=.62,thin=None):
    """A three-strand braid along a path (k,3)."""
    path=np.asarray(path,float); T=unit(np.gradient(path,axis=0))[None]; A,B=frame_of(T); s=np.r_[0,np.cumsum(np.linalg.norm(np.diff(path,axis=0),axis=1))]; th=np.ones(len(path)) if thin is None else thin; out=[]
    for j in range(3):
        w=2*np.pi*(s/step/1.5+j/3); c=path+A[0]*(width*.62*th*np.sin(w))[:,None]+B[0]*(width*.42*th*np.sin(2*w))[:,None]; out.append(rope(c,n//3,rng,r*th,.9,fuzz=.05))
    return np.concatenate(out)
def ball(c,R,rng,n=12000,turns=22,wide=.62,k=26,squash=1.,axis=None):
    """A bun: broad locks wound round and round a ball."""
    out=[]; m=n//turns
    for j in range(turns):
        ax=unit(rng.normal(0,1,3)*[.9,1.,.55]+np.array([0,-.9,.35])*(j%3==0)+np.array([.0,.2,1.1])*(j%3==1)); u=unit(np.cross(ax,[.3,.2,1.])); v=np.cross(ax,u); a0=rng.uniform(0,6.28); t=np.linspace(0,rng.uniform(2.6,4.4),k); rr=R*rng.uniform(.80,1.0); sp=rng.uniform(-.28,.28); L=np.cos(a0+t)[:,None]*u+np.sin(a0+t)[:,None]*v+ax*(sp*(t-t.mean()))[:,None]*.5; L=unit(L); q=np.empty((m,k,3)); off=np.clip(rng.normal(0,.5,m),-1.1,1.1)*wide; dep=rng.uniform(-.30,.06,m)-.22*np.abs(off/wide)**2*wide
        q=(L[None]*(rr+dep)[:,None,None]+ax[None,None]*(off[:,None]*np.sin(np.linspace(.25,np.pi-.25,k))[None])[...,None]); q=unit(q)*(rr+dep)[:,None,None]; out.append(q)
    m=n//3; ax=unit(rng.normal(0,1,(m,3))); u=unit(np.cross(ax,[.3,.2,1.])); v=np.cross(ax,u); t=rng.uniform(0,6.28,m)[:,None]+np.linspace(0,2.4,k)[None]; out.append((np.cos(t)[...,None]*u[:,None]+np.sin(t)[...,None]*v[:,None])*(R*rng.uniform(.60,.76,m))[:,None,None])      # hair all the way in: no light shines through
    q=np.concatenate(out); q[...,2]*=squash; return q+np.asarray(c,float)
def bun(c,R,rng,n,turns,wide,frizz=(.04,1.6,.03,.6)): q=fine(ball(c,R,rng,n,turns,wide),rng,*frizz); return q,rng.uniform(.0065,.0105,len(q))
def rad(rng,n,be=None,a=.0060,b=.0100): r=rng.uniform(a,b,n); return r if be is None else r*(.55+.45*ss(0,9,be))
def fine(q,rng,amt=.035,fr=1.6,share=.03,far=.5): return wisps(q,rng,amt,fr,share,far)
def babies(V,F,rng,line,n=1500,ln=1.3,way=None):
    """Short fine hair that starts in front of the real hairline and softens it."""
    n=int(n*.7); ln*=.75
    P,Nn,Q=spoints(V,n*14,rng,scalp(line,seed=11,soft=1.,shift=-2.4)); be=behind(Q,line); m=(be<2.4)&(angles(Q)[1]>-28); P,Nn,Q,be=P[m][:n],Nn[m][:n],Q[m][:n],be[m][:n]; w=way(P) if way else V3(.35*sgn(P[:,0]),.9,.35); q=grow(P,Nn,F,lambda p,t,i:w+rng.normal(0,.0,P.shape),np.full(len(P),ln)*rng.uniform(.35,1.1,len(P))*ss(-4.5,2.,be),k=8,vol=lambda t:np.full(len(P),.03+.05*t),lift=.25,stiff=.6); return fine(q,rng,.04,1.2,.1,.3),rng.uniform(.0020,.0034,len(q))
# ── short cuts ──
def buzz(V,F,rng,line='masc',ln=.38,n=52000,keep=None):
    P,Nn,Q=spoints(V,n,rng,keep or scalp(line,seed=2,soft=3.4)); x=P[:,0]; w=V3(.1*sgn(x),-.55+.9*ss(-2,6,P[:,1]),-.35); q=grow(P,Nn,F,lambda p,t,i:w+0*p,np.full(len(P),ln)*rng.uniform(.6,1.1,len(P)),k=4,lift=.62,stiff=.7,smooth=0); return q,rng.uniform(.0050,.0078,len(q))
def h1(V,F,rng): return dict(front=[buzz(V,F,rng)])
def textured(V,F,rng,n=56000,line='masc',top=5.6,side=2.0,dirn=(-.55,-.75,.25),mess=.75,vol=1.5,seed=1,fringe=1.,m=420,tight=.72,k=18,part=None,low=(14,36),liftf=.72,curl=1.,sidedir=(.05,.55,-.95),small=1.):
    """Short at the sides, longer on top, falling in separate locks."""
    P,Nn,Q=spoints(V,n,rng,scalp(line,seed=3+seed,soft=4.)); az,el=angles(Q); x,y,z=P.T; tp=ss(*low,el+4*tex(P,.35,seed+30)); front=ss(3,-7,y); be=behind(Q,line); c,i=locks(P,m,rng); r2=rng.normal(0,1,(m,3)); ang=r2[i]; ll=rng.uniform(.74,1.18,m)[i]; lay=(.35+.65*rng.random(m))[i]*(.55+.45*rng.random(len(P)))
    dx=np.full(len(P),dirn[0]) if part is None else dirn[0]*np.where(x<part+.25*tex(P,1.2,7),1.,-1.)*1.; base=V3(dx,np.full(len(P),dirn[1])*(.35+.65*front)+.45*(1-front),np.full(len(P),dirn[2])); dn=V3(sidedir[0]*sgn(x),sidedir[1],sidedir[2])
    def comb(p,t,i_): cl=V3(-ang[:,1],ang[:,0],-.35-.55*t*fringe*np.ones(len(p)))*.75*t*mess*curl; return (base+ang*[.55,.35,.18]*mess+cl)*tp[:,None]+(dn+ang*.16)*(1-tp)[:,None]
    ln=(side*np.interp(el,[-45,-10,10,20],[.35,.55,.85,1.15])*(1-tp)+top*tp*(1+.10*front))*ll*rng.uniform(.84,1.05,len(P)); vv=vol*tp*lay*(.55+.45*front)*ss(-2,10,be)
    if small<1.: sm=ss(part-.3,part+.5,x)*tp; ln=ln*(1-(1-small)*sm); vv=vv*(1-.55*sm)              # the short side of a parting
    q=grow(P,Nn,F,comb,ln,k=k,vol=lambda t:.06+.20*lay*(1-tp)*(side>.8)+vv*np.sin(np.pi*min(1,t*.86+.05)**.72),lift=liftf,stiff=.66,free=lambda p,t:np.full(len(p),.22)); w=np.linspace(0,1,k)[None,:,None]; cc=np.zeros((m,k,3)); np.add.at(cc,i,q); cc/=np.maximum(np.bincount(i,minlength=m),1)[:,None,None]; q=q+(cc[i]-q)*(tight*ss(.15,1.,w)*(.35+.65*tp[:,None,None])); q,_=clump(q,2600,rng,.45,.2); q=fine(q,rng,.035,1.5,.05,.7); return keepoff(q,F,.03),rad(rng,len(q),be,.0062,.0098)
def h2(V,F,rng): return dict(front=[textured(V,F,rng)])
def h3(V,F,rng):                                           # parted at the side, swept over with volume
    return dict(front=[textured(V,F,rng,top=7.4,side=1.2,dirn=(-1.0,.22,.30),mess=.22,vol=2.2,seed=4,fringe=.25,m=300,tight=.50,part=3.9,low=(24,38),curl=.6,small=.36),babies(V,F,rng,'masc',900,.9)])
def h4(V,F,rng):                                           # curly on top, short at the sides
    q,r=textured(V,F,rng,n=60000,top=6.2,side=1.9,dirn=(-.15,-.45,.55),mess=.95,vol=2.6,seed=6,fringe=1.1,m=360,tight=.80,k=30,liftf=.95); P=q[:,0]; el=np.degrees(np.arctan2(P[:,2]-C0[2],np.hypot(P[:,0],P[:,1]-C0[1]))); tp=ss(8,30,el); c,i=locks(P,430,rng,.12); q2=coil(q,i,430,rng,.46,2.5,own=.30); q=q+(q2-q)*tp[:,None,None]; return dict(front=[(keepoff(fine(q,rng,.03,2.,.03,.4),F,.03),r)])
def h8(V,F,rng):                                           # spikes
    P,Nn,Q=spoints(V,54000,rng,scalp('masc',seed=9,soft=4.)); az,el=angles(Q); x,y,z=P.T; tp=ss(12,34,el); be=behind(Q,'masc'); m=300; c,i=locks(P,m,rng,.06); an=rng.normal(0,1,(m,3))[i]; ll=rng.uniform(.60,1.2,m)[i]; out=V3(x*.07,-.32*np.ones(len(P)),1.15*np.ones(len(P)))+an*[.30,.26,.10]
    comb=lambda p,t,i_: out*tp[:,None]+(V3(.25*sgn(x),.35,-.75)+an*.2)*(1-tp)[:,None]
    ln=(1.5*(1-tp)+3.7*tp)*ll*rng.uniform(.88,1.04,len(P)); q=grow(P,Nn,F,comb,ln,k=16,vol=lambda t:np.full(len(P),.05),lift=1.0,stiff=.72,free=lambda p,t:np.zeros(len(p))); w=np.linspace(0,1,16)[None,:,None]; cc=np.zeros((m,16,3)); np.add.at(cc,i,q); cc/=np.maximum(np.bincount(i,minlength=m),1)[:,None,None]; q=q+(cc[i]-q)*(.84*ss(.1,1.,w)*(.40+.60*tp[:,None,None])); return dict(front=[(keepoff(fine(q,rng,.03,1.4,.05,.5),F,.03),rad(rng,len(q),be,.0065,.0100))])
def h9(V,F,rng):                                           # afro
    P,Nn,Q=spoints(V,64000,rng,scalp('low',seed=12,soft=2.4,shift=.4)); be=behind(Q,'low'); C=C0+np.array([0,.6,1.0]); out=unit(P-C); R=np.array([10.6,10.2,11.4]); r1=1/np.sqrt(((out/R)**2).sum(1)); end=C+out*(r1*rng.uniform(.90,1.02,len(P))*(1+.03*tex(P,.8,4)))[:,None]; k=34; t=np.linspace(0,1,k)[None,:,None]; q=P[:,None]*(1-t)+end[:,None]*t+rng.normal(0,.10,(len(P),1,3))*t*3; m=9000; c,i=locks(P,m,rng,.05); q=coil(q,i,m,rng,.20,.95,own=.5,var=.4); ln=np.linalg.norm(end-P,axis=1); low=(q[...,2]<4)&(np.abs(q[...,0])<7.2)&(q[...,1]<-4); ok=~low.any(1); r2=np.random.default_rng(8); u,ru=fill(V,F,r2,110000,.85,.007,.0105,way=lambda P:unit(P-C)+r2.normal(0,.5,P.shape)); u=coil(u,np.arange(len(u)),len(u),r2,.10,.7,own=.5); return dict(front=[(q[ok],rng.uniform(.0060,.0095,ok.sum())),(keepoff(u,F,.02),ru)])
def h11(V,F,rng):                                          # pixie
    r2=np.random.default_rng(8); return dict(front=[fill(V,F,r2,part=3.4),seam(V,F,r2,.9,part=3.4),edge(V,F,r2,6000,1.3,part=3.4),textured(V,F,rng,line='fem',top=6.6,side=3.4,dirn=(-.95,-.62,.18),mess=.42,vol=1.15,seed=12,fringe=.7,m=300,tight=.60,low=(4,30),sidedir=(-.10,-.05,-1.),part=3.4),babies(V,F,rng,'low',800,.8)])
def h12(V,F,rng):                                          # mohawk
    def strip(Q): x=Q[:,0]; az,el=angles(Q); return scalp('masc',seed=5,soft=3.)(Q)*ss(3.15,2.6,np.abs(x)+.14*np.sin(Q[:,1]*3))*(Q[:,2]>-1)
    P,Nn,Q=spoints(V,34000,rng,strip); x,y,z=P.T; m=150; c,i=locks(P,m,rng,.05); an=rng.normal(0,1,(m,3))[i]; C=C0+np.array([0,1.,0]); up=unit(P-C); w=V3(-x*.13+an[:,0]*.12,up[:,1]*.75-.10+an[:,1]*.10,up[:,2]+.50); ln=np.interp(y,[-8,-5,2,9],[3.6,4.9,5.0,3.6])*rng.uniform(.9,1.03,len(P))*rng.uniform(.88,1.08,m)[i]; q=grow(P,Nn,F,lambda p,t,j:w,ln,k=16,vol=lambda t:np.full(len(P),.04),lift=1.,stiff=.74,free=lambda p,t:np.zeros(len(p))); wt=np.linspace(0,1,16)[None,:,None]; cc=np.zeros((m,16,3)); np.add.at(cc,i,q); cc/=np.maximum(np.bincount(i,minlength=m),1)[:,None,None]; q=q+(cc[i]-q)*(.70*ss(.1,1.,wt)); sides=buzz(V,F,rng,'masc',.16,42000,lambda Q:scalp('masc',seed=5,soft=3.4)(Q)*(np.abs(Q[:,0])>2.5)*.85); return dict(front=[(fine(q,rng,.02,1.4,.03,.4),rad(rng,len(q),None,.0065,.010)),sides])
def h19(V,F,rng):                                          # slicked back
    P,Nn,Q=spoints(V,56000,rng,scalp('masc',seed=14,soft=4.2)); az,el=angles(Q); x,y,z=P.T; tp=ss(14,34,el); be=behind(Q,'masc'); c,i=locks(P,240,rng,.06); an=rng.normal(0,1,(240,3))[i]; lay=rng.random(len(P)); w=V3(-x*.02+.07*an[:,0],np.ones(len(P)),.62*ss(-3,-8,y)-.10*ss(-2,4,y)+.03*an[:,2])*tp[:,None]+V3(.03*sgn(x),1.,-.42)*(1-tp)[:,None]
    q=grow(P,Nn,F,lambda p,t,j:w,((5.0-3.9*ss(2.5,-.5,y)*ss(7.5,5.,z))*(1-tp)+13.*tp)*rng.uniform(.88,1.05,len(P)),k=24,vol=lambda t:.05+(.22+1.25*tp*ss(-1,9,be))*(.45+.55*lay)*np.sin(np.pi*min(1,t*.75+.10)**.6),lift=.50,stiff=.6,free=lambda p,t:np.full(len(p),.5)); q,_=clump(q,1500,rng,.62,.12); q,_=clump(q,300,rng,.40,.2); return dict(front=[(keepoff(fine(q,rng,.015,1.3,.012,.35),F,.03),rad(rng,len(q),be,.0062,.0098)),babies(V,F,rng,'masc',900,.9)])
# ── long hair ──
def flowing(V,F,rng,n=60000,wave=0.,L0=44.,part=0.,cover=1.,vol=1.,line='fem',seed=5,k=44,wlen=7.4,ends=.80,inward=0.,fwd=-1.2,keep=None,frame=0.):
    P,Nn,Q=spoints(V,n,rng,keep or scalp(line,seed=seed,soft=4.4)); x,y,z=P.T; sd=sgn(x-part+.07*tex(P,1.1,3)); lay=rng.random(len(P)); front=ss(2,-6,y); be=behind(Q,line); l1=tex(P,.55,8); l2=tex(P,.9,18); s0=V3(sd*(1.0+.12*l2),-.16*front*cover+.60*(1-front)+.10*l1,-.22-.30*front); fw=y<rng.normal(fwd,.6,len(P)); top=ss(1.6,.0,np.abs(x-part))*front; xT=sd*(4.9+4.6*np.clip((y+8.6)/(fwd+8.6),0,1)**.8+.35*l2)      # where a lock lies on the chest: hair from beside the face inside, the rest further out
    def pull(p,t,i):
        ax=np.abs(p[:,0]); f=ss(8.2,5.8,ax)*ss(-2.5,-6.5,p[:,1])*ss(10.0,7.0,p[:,2])*ss(-9.5,-6.5,p[:,2]); hs=ss(8,2,p[:,2]); w=V3(sd*f*2.2,f*.3,0*f); w[:,0]+=-sd*(.30*ss(8.6,10.6,ax)*hs+.10*ss(8.8,10.5,ax)*(1-hs)); low=ss(5.,-5.,p[:,2]); w[:,1]+=np.where(fw,-.95*ss(-10.6,-7.,p[:,1]),.95*ss(9.,6.,p[:,1]))*low+np.where(fw,-.10,.25)*hs; w[:,0]+=np.where(fw,np.clip(.20*(xT-p[:,0]),-.55,.55),-sd*.12*ss(6.,8.,ax))*low
        if inward: w[:,0]-=sd*inward*ss(.62,1.,t)
        return w
    ln=L0*rng.uniform(ends,1.03,len(P)); gap=.05+(.62*lay**1.2+.22*lay*l2.clip(0,1))*vol*ss(-1,16,be); q=hang(P,Nn,F,s0,ln,k=k,lift=(.42+.30*ss(3,18,be))*(1-.5*top),stiff=.70,settle=.14,pull=pull,gap=gap)
    if wave: q=waves(q,P,rng,wave,wlen,.10,size=.30,tight=2.2)
    q,_=clump(q,1600,rng,.55,.10); q,_=clump(q,260,rng,.42,.22); q=fine(q,rng,.045,2.2,.02,.9); q=keepoff(q,F,.04); e=q[:,-1]; ok=clear_face(q)&~((e[:,2]>-15.5)&(np.abs(e[:,0])>9.6)&(np.abs(e[:,1])<6)&(L0>28)); ok&=fw|(L0<=28)|~((q[...,2]<-8.6)&(q[...,1]<2.2)).any(1);      # behind the shoulder means behind it
    if part==0. and line=='fem': X,Y,Z_=q[...,0],q[...,1],q[...,2]; ok&=~((Z_>6.2)&(Z_<9.7)&(Y<-4.)&(np.abs(X)<6.1*np.clip(1-((Z_-6.2)/3.5)**2.4,0,1)**.5)).any(1)      # no loose lines over the forehead: it ends in a round arch, never in a point up to the crown
    return q[ok],rad(rng,len(q),be)[ok],fw[ok]
def parted(V,F,rng,n=30000,gap=.34,T=(7.9,1.6,.4)):
    """The hair that lies on the head left and right of a middle parting, from the hairline to behind the ears. Whatever falls over it, no scalp shows."""
    out=[]; sc=scalp('low',seed=5,soft=2.2,rough=.8)
    for s in(-1,1): out.append(pulled(V,F,rng,(s*T[0],T[1],T[2]),n,line='low',spread=1.6,gap=gap,keep=lambda Q,s=s:sc(Q)*(s*Q[:,0]>-.12+.10*np.sin(Q[:,1]*4)),lean=lambda p,t:V3(0*p[:,0],.10*(1-t)*np.ones(len(p)),-.05*np.ones(len(p)))))
    return out+[fill(V,F,rng),seam(V,F,rng),edge(V,F,rng)]
def edge(V,F,rng,n=11000,ln=1.9,part=0.,way=None):
    """Fine hair along the front of a middle parting, combed out of the face, so the hairline is soft and closed."""
    P,Nn,Q=spoints(V,n*5,rng,scalp('low',seed=5,soft=2.2,rough=.8,shift=-.7)); be=behind(Q,'low'); m=(be<6)&(np.abs(angles(Q)[0])<58); P,Nn,be=P[m][:n],Nn[m][:n],be[m][:n]; sd=np.where(P[:,0]-part+rng.normal(0,.2,len(P))>=0,1.,-1.); w=way(P) if way else V3(sd*(.55+.05*np.abs(P[:,0])),.75*np.ones(len(P)),.45-.13*np.abs(P[:,0])); q=grow(P,Nn,F,lambda p,t,i:w,np.full(len(P),ln)*rng.uniform(.5,1.2,len(P)),k=9,vol=lambda t:np.full(len(P),.03+.12*t),lift=.22,stiff=.6); return fine(q,rng,.03,1.2,.04,.25),rng.uniform(.0040,.0070,len(q))*(.6+.4*ss(-1.,3.,be))
def fill(V,F,rng,n=90000,ln=1.1,a=.0065,b=.0095,part=0.,way=None):
    """Short hair between the long strands all over the front and top, so no skin shines through where the hair is pulled tight."""
    P,Nn,Q=spoints(V,n,rng,lambda Q:scalp('low',seed=5,soft=2.4,shift=1.2)(Q)*(Q[:,1]<5.)); be=behind(Q,'low'); sd=np.where(P[:,0]-part+rng.normal(0,.2,len(P))>=0,1.,-1.); w=way(P) if way else V3(sd*.75,.7*np.ones(len(P)),.25-.09*np.abs(P[:,0])); q=grow(P,Nn,F,lambda p,t,i:w,np.full(len(P),ln)*rng.uniform(.6,1.2,len(P)),k=6,vol=lambda t:np.full(len(P),.03+.05*t),lift=.22,stiff=.6,smooth=1); return fine(q,rng,.02,1.2,.02,.2),rng.uniform(a,b,len(q))*(.6+.4*ss(0.,4.,be))
def seam(V,F,rng,wide=.75,n=26000,ln=.8,part=0.):
    """A parting is a fine line between two halves, not a strip of skin: short hair fills it."""
    sc=scalp('low',seed=5,soft=2.4,shift=2.); P,Nn,Q=spoints(V,n,rng,lambda Q:sc(Q)*ss(wide,wide*.55,np.abs(Q[:,0]-part))*(Q[:,2]>8.)); sd=np.where(P[:,0]-part+rng.normal(0,.30,len(P))>=0,1.,-1.); w=V3(sd*.9,.55*np.ones(len(P)),-.10*np.ones(len(P))); q=grow(P,Nn,F,lambda p,t,i:w,np.full(len(P),ln)*rng.uniform(.6,1.25,len(P)),k=6,vol=lambda t:np.full(len(P),.04+.07*t),lift=.30,stiff=.6,smooth=1); return fine(q,rng,.02,1.2,.02,.2),rng.uniform(.0060,.0090,len(q))
def split(q,r,fw):
    """What hangs behind the shoulders goes to the layer drawn before the head."""
    b=~fw&(q[:,-1,2]<-2)&(q[:,-1,1]>-1.5); return dict(front=[(q[~b],r[~b])],back=[(q[b],r[b])])
def under(V,F,rng,n=16000,L0=30.,line='fem'):
    """The dark mass of hair behind the neck."""
    P,Nn,Q=spoints(V,n,rng,lambda Q:scalp(line,seed=5,soft=4.)(Q)*(Q[:,1]>1.5)*(Q[:,2]<9)); x,y,z=P.T; q=hang(P,Nn,F,V3(x*.05,.5,-1.),L0*rng.uniform(.85,1.02,len(P)),k=30,lift=.4,stiff=.6,pull=lambda p,t,i:V3(-.05*p[:,0],.25,0),gap=.1+.8*rng.random(len(P))); return keepoff(fine(q,rng,.04,2.,.02,.5),F,.05),rng.uniform(.007,.011,len(q))
def h6(V,F,rng): d=split(*flowing(V,F,rng,n=70000,fwd=.8)); r2=np.random.default_rng(8); d['front']+=parted(V,F,r2)+[babies(V,F,r2,'low',1300,1.,lambda P:V3(sgn(P[:,0])*.9,.5,.2))]; d['back'].append(under(V,F,rng,L0=40.)); return d
def h13(V,F,rng): d=split(*flowing(V,F,rng,n=66000,wave=1.10,vol=1.25,fwd=0.)); r2=np.random.default_rng(8); d['front']+=parted(V,F,r2)+[babies(V,F,r2,'low',1300,1.,lambda P:V3(sgn(P[:,0])*.9,.5,.2))]; d['back'].append(under(V,F,rng,L0=38.)); return d
def bangs(V,F,rng,n=9000,cut=6.5,wide=5.6,depth=3.6,sweep=0.,open_=0.,thick=.7):
    """Hair from the front of the crown that falls over the forehead."""
    P,Nn,Q=spoints(V,n,rng,lambda Q:scalp('fem',seed=5,soft=3.)(Q)*(Q[:,1]<-8.3+depth)*(np.abs(Q[:,0])<wide+.4*np.sin(Q[:,1]*3))*(Q[:,2]>8.5)); x,y,z=P.T; lay=rng.random(len(P)); c,i=locks(P,46,rng,.08); an=rng.normal(0,1,(46,2))[i]; T=V3(x*(1.03+.02*an[:,0])+sweep*(z-6)*.12,0,0); w=V3(x*.045+.05*an[:,0]+sweep,-1.*np.ones(len(P)),.12*np.ones(len(P))); L0=(z-cut)*1.25+6.+(y+8.2)*1.0; q=hang(P,Nn,F,w,np.maximum(L0,2.),k=20,lift=.55,stiff=.52,settle=.34,pull=lambda p,t,j:V3(sweep*.5+.03*p[:,0],-.10,0),gap=.12+thick*lay); q,_=clump(q,150,rng,.50,.25); q=trim_at(q,cut-.035*x**2+.16*an[:,1]+rng.normal(0,.10,len(P))); return keepoff(fine(q,rng,.02,1.3,.02,.3),F,.06),rad(rng,len(q),None,.0060,.0095)
def h7(V,F,rng):                                           # bob with a fringe
    q,r,fw=flowing(V,F,rng,n=56000,L0=30.,vol=1.15,ends=.96,k=38,inward=.0,fwd=3.5); q=trim_at(q,-6.9+rng.normal(0,.22,len(q))+.10*np.abs(q[:,0,0])); w=np.linspace(0,1,q.shape[1])[None,:]; q[...,0]-=np.sign(q[...,0])*.95*ss(.72,1.,w)*ss(5.,8.,np.abs(q[...,0])); front=(q[:,0,1]<-4.6)&(np.abs(q[:,0,0])<5.2); q,r,fw=q[~front],r[~front],fw[~front]; d=split(q,r,fw); r2=np.random.default_rng(8); d['front']+=[bangs(V,F,rng,13000),fill(V,F,r2,part=0.),seam(V,F,r2,1.2)]; u,ru=under(V,F,rng,14000,22.); d['back'].append((trim_at(u,-7.2+rng.normal(0,.2,len(u))),ru)); return d
def h16(V,F,rng):                                          # curtain bangs, shoulder length
    q,r,fw=flowing(V,F,rng,n=62000,L0=31.,wave=.45,wlen=11.,vol=1.15,ends=.88,k=38,inward=.10,fwd=.8); d=split(q,r,fw); P,Nn,Q=spoints(V,9000,rng,lambda Q:scalp('fem',seed=5,soft=3.)(Q)*(Q[:,1]<-4.4)*(np.abs(Q[:,0])<4.2)*(Q[:,2]>9.)); x,y,z=P.T; sd=sgn(x); c,i=locks(P,40,rng,.08); an=rng.normal(0,1,(40,2))[i]; lay=rng.random(len(P))
    b=hang(P,Nn,F,V3(sd*(.62+.10*an[:,0]),-1.05,-.10),(17.0+1.0*an[:,1])*rng.uniform(.80,1.03,len(P)),k=30,lift=.75,stiff=.74,settle=.18,pull=lambda p,t,j:V3(sd*(.62*ss(.10,.40,t)*ss(8.4,6.8,np.abs(p[:,0]))+1.1*ss(7.2,5.6,np.abs(p[:,0]))*ss(8.6,6.5,p[:,2])-.35*ss(.72,1.,t)),.04,0),gap=.25+.8*lay); b,_=clump(b,120,rng,.55,.2); b=keepoff(fine(b,rng,.03,1.6,.02,.4),F,.08); ok=clear_face(b,wide=5.9,high=6.6); d['front'].append((b[ok],rad(rng,len(b),None,.0060,.0095)[ok])); r2=np.random.default_rng(8); d['front']+=parted(V,F,r2)+[babies(V,F,r2,'low',1300,1.,lambda P:V3(sgn(P[:,0])*.9,.5,.2))]; d['back'].append(under(V,F,rng,14000,24.)); return d
def h15(V,F,rng):                                          # locs
    P,Nn,Q=spoints(V,9000,rng,scalp('fem',seed=7,soft=2.,shift=2.)); pick=[]; 
    for j in rng.permutation(len(P)):
        if all(np.linalg.norm(P[j]-P[i])>1.42 for i in pick): pick.append(j)
        if len(pick)>=150: break
    pick=np.array(pick); P,Nn=P[pick],Nn[pick]; x,y,z=P.T; sd=sgn(x-.6+.5*tex(P,1.,3)); fw=y<-1.5; lay=rng.random(len(P)); front=ss(2,-6,y); s0=V3(sd*(.9+.2*rng.normal(0,1,len(P))),-.25*front+.6*(1-front),.05*np.ones(len(P)))
    def pull(p,t,i): ax=np.abs(p[:,0]); f=ss(8.4,6.,ax)*ss(-2.5,-6.5,p[:,1])*ss(10.,7.,p[:,2])*ss(-9.5,-6.5,p[:,2]); low=ss(1,-7,p[:,2]); w=V3(sd*f*2.4,f*.3,0*f); w[:,0]-=sd*.3*ss(9.4,11.4,ax); w[:,1]+=np.where(fw,-.40*ss(-8.2,-4.2,p[:,1]),.42)*low; return w
    q=hang(P,Nn,F,s0,rng.uniform(27,40,len(P)),k=48,lift=.85,stiff=.80,settle=.12,pull=pull,gap=.45+1.5*lay); q=waves(q,P,rng,.22,9.,.1); q=keepoff(q,F,.42); ok=clear_face(q,wide=6.2)&~((q[...,2]>6.2)&(q[...,2]<9.9)&(q[...,1]<-4.)&(np.abs(q[...,0])<6.3*np.clip(1-((q[...,2]-6.2)/3.7)**2.4,0,1)**.5)).any(1); q,fw=q[ok],fw[ok]; A=[];B=[]
    for j in range(len(q)): 
        th=np.r_[np.linspace(.26,.40,8),np.full(34,.40),np.linspace(.40,.20,6)]*rng.uniform(.85,1.15)*(1+.10*np.sin(np.arange(48)*rng.uniform(.9,1.6)+j)); (A if fw[j] or q[j,-1,1]<-1.5 else B).append(rope(q[j],260,rng,th,3.2,fuzz=.045))
    r=lambda L:[(np.concatenate(L),rng.uniform(.0085,.0125,sum(map(len,L))))] if L else []; return dict(front=r(A)+[fill(V,F,rng,130000,.8,.0085,.0125),seam(V,F,rng),edge(V,F,rng)],back=r(B))
# ── tied hair ──
def above(q,by=-.8):
    """Strands that never cross the forehead below the hairline."""
    n,k,_=q.shape; Q=q.reshape(-1,3); az,el=angles(Q); return ~((behind(Q,'low')<by)&(np.abs(az)<50)&(Q[:,1]<-3.)).reshape(n,k).any(1)
def pulled(V,F,rng,T,n=46000,line='fem',spread=.75,gap=.55,keep=None,lean=None,seed=5,k=26,part=None):
    P,Nn,Q=spoints(V,n,rng,keep or scalp(line,seed=seed,soft=4.2)); be=behind(Q,line); lay=rng.random(len(P)); T=np.asarray(T,float); e=T+unit(rng.normal(0,1,(len(P),3)))*(spread*np.sqrt(rng.random(len(P))))[:,None]; q=drawn(P,Nn,F,e,k,.07+gap*lay*ss(-1,16,be)*(1+.35*tex(P,.7,6)),lean=lean); q,_=clump(q,1500,rng,.50,.10); q,_=clump(q,220,rng,.30,.2); q=keepoff(fine(q,rng,.02,1.4,.012,.45),F,.03); r=rad(rng,len(q),be)
    if line=='low': ok=above(q); q,r=q[ok],r[ok]
    return q,r
def loose(V,F,rng,sides=(-1,1),n=110,L0=8.5):
    """A few fine strands left out in front of the ears."""
    out=[]
    for s in sides:
        P,Nn,Q=spoints(V,n*16,rng,lambda Q:scalp('fem',seed=5,soft=2.,shift=-2.)(Q)*(np.hypot(Q[:,0]-s*6.35,Q[:,2]-7.0)<1.25)*(Q[:,1]<-2.5)); P,Nn=P[:n],Nn[:n]; q=hang(P,Nn,F,V3(s*.10,-.35,-.9)*np.ones((len(P),1)),L0*rng.uniform(.45,1.05,len(P)),k=30,lift=.30,stiff=.72,settle=.25,pull=lambda p,t,i:V3(-s*.10*ss(8.0,9.,np.abs(p[:,0])),-.02,0*p[:,0]),gap=.10+.25*rng.random(len(P))); q=waves(q,P,rng,.26,6.5,.2,size=.2,tight=2.5); q,_=clump(q,4,rng,.70,.15); out.append(keepoff(q,F,.05))
    q=np.concatenate(out); return q,rng.uniform(.0042,.0070,len(q))
BACK=lambda P:V3(.25*sgn(P[:,0]),.95,.55)
def h5(V,F,rng): c=(.3,1.6,16.7); up=lambda P:V3(-.05*P[:,0],.85*np.ones(len(P)),.62*np.ones(len(P))); return dict(front=[fill(V,F,np.random.default_rng(8),way=up),edge(V,F,np.random.default_rng(9),way=up),pulled(V,F,rng,(0,1.2,14.7),spread=2.0,line='low'),bun(c,3.55,rng,17000,30,.80,(.05,1.6,.03,.8)),loose(V,F,rng),babies(V,F,rng,'low',1500,1.2,BACK)])
def h14(V,F,rng):
    out=[]
    for s in(-1,1):
        sc=scalp('low',seed=5,soft=2.2,rough=.8); out.append(pulled(V,F,rng,(s*5.4,.4,12.9),26000,line='low',spread=1.5,keep=lambda Q,s=s:sc(Q)*(s*Q[:,0]>-.12+.10*np.sin(Q[:,1]*4)))); out.append(bun((s*6.2,.2,14.9),2.85,rng,12000,24,.70))
    return dict(front=out+[fill(V,F,rng),seam(V,F,rng),edge(V,F,rng),loose(V,F,rng,n=140),babies(V,F,rng,'low',1300,1.1,lambda P:V3(sgn(P[:,0])*.8,.4,.7))])
def h17(V,F,rng):                                          # top knot, faded sides
    top=lambda Q:scalp('masc',seed=5,soft=3.6)(Q)*ss(20,29,angles(Q)[1]+2*np.sin(Q[:,1]*.7)); fade=lambda Q:scalp('masc',seed=5,soft=3.6)(Q)*ss(31,24,angles(Q)[1])*ss(-34,8,angles(Q)[1]); return dict(front=[buzz(V,F,rng,'masc',.30,46000,fade),pulled(V,F,rng,(0,1.0,15.0),36000,'masc',spread=1.0,keep=top,gap=.75),bun((0,1.2,16.3),2.35,rng,11000,22,.58,(.04,1.5,.03,.6)),babies(V,F,rng,'masc',900,.9,BACK)])
def tail(pts,n,rng,r,k=46,wave=.5,flare=.35):
    c=curve(pts,k); t=np.linspace(0,1,k); R=r*(.62+.38*ss(0,.12,t))*(1+flare*ss(.1,.8,t)); q=rope(c,n,rng,R,.05,fuzz=.10,flat=.72); P=q[:,3]; q=q+(np.sin(t[None,:]*2*np.pi*2.2+tex(P*3,1.,2)[:,None]*1.2)*wave*ss(.15,.5,t)[None])[...,None]*np.array([1.,.35,.2]); q,_=clump(q,900,rng,.4,.2); q,_=clump(q,90,rng,.40,.3); return fine(q,rng,.05,2.2,.02,.7),rng.uniform(.0065,.0105,n)
def h10(V,F,rng):                                          # ponytail over one shoulder
    over=lambda P:V3(.55+.055*P[:,0],.62*np.ones(len(P)),.40-.11*np.abs(P[:,0]+2.)); a=pulled(V,F,rng,(6.0,5.6,-2.6),52000,line='low',spread=.95,gap=.75,lean=lambda p,t:V3(0*p[:,0],.35*(1-t)*np.ones(len(p)),-.18*np.ones(len(p)))); t,r=tail([(6.0,5.6,-2.6),(7.9,3.2,-5.6),(8.6,-1.6,-8.8),(8.4,-6.0,-12.4),(7.8,-7.6,-17.),(7.4,-7.8,-24.)],15000,rng,1.75); t=keepoff(t,F,.05); c=curve([(6.0,5.6,-2.6),(7.9,3.2,-5.6)],12)[1:5]; q,ra=a; return dict(front=[fill(V,F,np.random.default_rng(8),way=over),edge(V,F,np.random.default_rng(9),way=over),a,(t,r),loose(V,F,rng),babies(V,F,rng,'low',1500,1.2,BACK)])
def h18(V,F,rng):                                          # two braids
    out=[]
    for s in(-1,1):
        sc=scalp('low',seed=5,soft=2.2,rough=.8); T=(s*7.7,1.2,-1.6); out.append(pulled(V,F,rng,T,27000,line='low',spread=.85,gap=.60,keep=lambda Q,s=s:sc(Q)*(s*Q[:,0]>-.12+.10*np.sin(Q[:,1]*4)),lean=lambda p,t:V3(0*p[:,0],.20*(1-t)*np.ones(len(p)),0*p[:,0]))); c=curve([T,(s*8.5,-1.4,-5.2),(s*8.7,-5.2,-9.2),(s*8.0,-7.4,-13.6),(s*7.5,-8.0,-19.),(s*7.3,-8.0,-25.)],110); b=plait(c,9000,rng,1.35,2.9,.70); out.append((keepoff(b,F,.05),rng.uniform(.0070,.0110,len(b))))
    return dict(front=out+[fill(V,F,rng),seam(V,F,rng),edge(V,F,rng),loose(V,F,rng,n=100,L0=8.),babies(V,F,rng,'low',1400,1.1,lambda P:V3(sgn(P[:,0])*.9,.5,.1))])
CUTS={i:globals()[f'h{i}'] for i in range(1,20)}
