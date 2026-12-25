"""Facial hair grown on the face."""
from hair import *
def cheek(ax,k):                                           # lowest canonical height where the cheek line runs, by distance from the middle
    T={'full':([0,2.5,2.8,3.8,4.8,5.8,6.6,7.0,7.4],[-4.55,-4.5,-2.75,-3.05,-2.55,-1.25,.7,2.2,3.5]),'short':([0,2.5,2.8,3.8,4.8,5.8,6.6,7.0,7.4],[-4.6,-4.55,-3.0,-3.4,-3.1,-1.9,.4,2.2,3.5]),'chin':([0,1.9,2.5,2.9,3.1],[-4.7,-4.9,-5.4,-6.2,-20]),'strap':([0,1.5,2.6,3.6,4.8,5.8,6.6,7.0,7.4],[-6.3,-6.2,-5.7,-5.0,-3.9,-2.4,.2,2.2,3.5])}[k]; return np.interp(ax,*T)
def zone(style):
    """density at canonical points (world order x, −z, y)"""
    def keep(Q):
        x,y,z=Q.T; ax=np.abs(x); r=np.random.default_rng(4); wob=.16*np.sin(x*3.1+1)+.10*np.sin(x*7.3+z*2.); d=np.zeros(len(Q)); f=y<ss(-2,0,z)*0-1.2
        lip=closed(V0[[LM[i] for i in range(48,60)]][:,:2]); s=sdf(np.stack([x,z],1),lip); off=ss(.02,-.22,s)
        mo=ss(2.95,2.35,ax+.25*np.sin(z*5))*ss(-1.35,-1.72,z+.13*ax*0+.10*np.abs(ax-1.2)+wob*.5)*ss(-3.9,-3.3,z+.18*(ax<2.2))*(z>-4.1)
        mo=np.where((z<-2.9)&(ax<2.35),0,mo)*(1-.45*np.exp(-(x/.13)**2)*(z>-2.0)); corner=ss(3.25,2.8,ax)*ss(2.3,2.5,ax)*(z<-2.6)*(z>-5.2)
        neck=ss(-9.6,-8.3,z+.10*ax*0+.35*np.clip(ax-3,0,4)*-1.15+wob*0)                       # the jaw's edge, a finger above the throat
        soul=np.exp(-(x/.55)**2)*(z<-4.65)*(z>-6.0); low=ss(-4.75,-5.25,z+.9*np.exp(-(x/1.0)**2)*0)
        def body(k): zl=cheek(ax,k); return ss(.25,-.55,z-zl+wob)*neck
        if style in(1,4,7): b=body('full' if style!=7 else 'short'); bare=np.exp(-(((ax-1.35)/.80)**2+((z+5.0)/.42)**2)**1.5); inner=np.clip(1-1.15*bare,0,1); d=np.maximum(np.maximum(b*inner,mo),corner)
        elif style==2: d=mo
        elif style==5: d=mo
        elif style==3: d=np.maximum(np.maximum(body('chin'),mo*.9),np.maximum(soul,corner*(ax<3.1)))
        elif style==6: d=body('strap')
        return d*off*(y<-3.6)*(ax<7.35)
    return keep
def tash_tail(V,F,rng,s,n=1500):
    """The waxed end of a handlebar moustache."""
    c=curve([(s*1.6,-12.0,-2.15),(s*2.5,-11.4,-2.62),(s*3.35,-10.7,-2.62),(s*3.95,-10.3,-2.10),(s*3.95,-10.35,-1.50),(s*3.60,-10.7,-1.25)],26); p=c.copy(); d=F.dist(p); p+=F.norm(p)*(np.interp(np.linspace(0,1,26),[0,.4,1],[.16,.24,.42])-d)[:,None]; q=rope(p,n,rng,np.interp(np.linspace(0,1,26),[0,.35,.8,1],[.30,.24,.11,.03]),.9,fuzz=.02); return q
def beard(V,F,rng,style):
    n={1:36000,2:6000,3:15000,4:42000,5:5200,6:24000,7:38000}[style]; P,Nn,Q=spoints(V,n,rng,zone(style)); f=-Nn[:,1]; k=rng.random(len(P))<(ss(.12,.45,f) if style==1 else .22+.78*ss(-.05,.40,f)); P,Nn,Q=P[k],Nn[k],Q[k]      # seen edge-on, the same hairs would pile up into a line
    x,y,z=Q.T; ax=np.abs(x); sg=sgn(x); m=(z>-3.6)&(ax<3.1)&(y<-6); side=ss(2.6,5.5,ax); chin=np.exp(-(x/2.0)**2)*(z<-4.8)
    base={1:.105,2:.66,3:.75,4:2.6,5:.62,6:.62,7:.72}[style]; ln=np.full(len(P),base)*rng.uniform(.6,1.12,len(P)); r0=(.0026,.0044) if style==1 else (.0036,.0060)
    if style==4: ln*=np.where(m,.34,.42+.35*ss(6.6,4.4,ax)+.55*chin)
    if style in(3,7): ln*=np.where(m,.80,1+.45*chin-.35*ss(5,6.8,ax))
    if style in(2,5): ln*=np.interp(z,[-2.6,-1.4],[.62,1.1])
    jit=rng.normal(0,.20 if style!=1 else .35,(len(P),3)); c=rng.choice(len(P),max(30,len(P)//60),replace=False); _,i=cKDTree(P[c]).query(P); jit+=rng.normal(0,.22 if style!=1 else .1,(len(c),3))[i]
    dm=V3(sg*(.30+.62*ss(.1,2.2,ax)),-.10*np.ones(len(P)),-.95+.10*ss(.3,1.6,ax)); db=V3(sg*(.10-.22*chin+.10*side),.10*side-.22*chin,-1.*np.ones(len(P))); w=np.where(m[:,None],dm,db)
    if style==5: w=w+V3(sg*.9*ss(.6,2.,ax),0*ax,.25*ss(.6,2.,ax))
    curl=rng.uniform(-1,1,(len(P),1))*np.array([[.5,0,.0]])*(.9 if style==4 else .5); lay=rng.random(len(P)); out={1:.03,2:.11,3:.16,4:.55,5:.13,6:.13,7:.17}[style]; k=4 if style==1 else 12
    q=grow(P,Nn,F,lambda p,t,j:w+jit+curl*t,ln,k=k,vol=lambda t:.010+out*(.25+.75*lay)*np.sin(min(1,t*1.1)*1.6),lift={1:.55}.get(style,.40),stiff=.45,free=lambda p,t:np.full(len(p),.35),smooth=0 if style==1 else 2)
    if style!=1: q,_=clump(q,len(P)//26,rng,.45,.2); q=wisps(q,rng,.02 if style!=4 else .035,1.3,.03,.25)
    lip=closed(V[[LM[i] for i in range(48,60)]][:,:2]); e=sdf(q[:,-1][:,[0,2]],lip); ok=(e<.10)|(q[:,-1,1]>-8.5); q=keepoff(q[ok],F,.015); out=[(q,rng.uniform(*r0,len(q)))]
    if style==5: out+=[(t_,rng.uniform(.0036,.0060,len(t_))) for t_ in(tash_tail(V,F,rng,s) for s in(-1,1))]
    return out
