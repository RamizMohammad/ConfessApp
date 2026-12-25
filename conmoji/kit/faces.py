"""Face shapes, noses, eyes, mouths and brows: one table per avatar part, in the app's own order."""
from builds import *
from strands import *
def rbox(P,w,lo,hi):                                       # distance (cm) outside the middle of the face
    x,y=np.abs(P[:,0]),P[:,1]; dx=np.maximum(x-w,0); dy=np.maximum(np.maximum(lo-y,y-hi),0); return np.hypot(dx,dy)
def cached(key,make):
    p=f'{HERE}/cache/{key}.npy'
    if os.path.exists(p): return np.load(p).astype(np.float64)
    r=make(); os.makedirs(HERE+'/cache',exist_ok=True); np.save(p,r.astype(np.float16)); return r
# ── seven faces: oval, round, long, heart, square, diamond, triangle. Width at seven heights against the oval, and the chin ──
TT=[0,.25,.45,.62,.78,.90,1.]
FACES={0:None,1:([1.01,1.045,1.07,1.095,1.12,1.14,1.14],.42),2:([.99,.975,.98,.995,1.01,1.02,1.02],-.62),3:([1.02,1.01,.972,.935,.90,.88,.88],.06),4:([1.0,1.03,1.075,1.115,1.15,1.17,1.17],.05),5:([1.03,.992,.945,.915,.91,.91,.91],-.26),6:([.99,1.03,1.08,1.115,1.13,1.13,1.13],.14)}
def _face(i):
    w,dy=FACES[i]; d={}
    for lm in range(1,9):
        x,y,_=V0[LM[lm]]; t=np.clip((1.68-y)/9.28,0,1); k=np.interp(t,TT,w)-1; d[lm]=(k*abs(x),dy*np.interp(t,[0,.4,.66,.85,.95,1],[0,.10,.32,.68,.95,1]))
    W=warp(d,.8,.9); m=ss(.1,2.3,rbox(V0,2.7,-4.55,7.)); W*=m[:,None]
    P=V0; cheek={1:.32,2:-.10,3:.10,4:-.05,5:-.12,6:.12}[i]; c=both(P,(4.6,-2.2,8.2),(1.9,1.7,3)); W+=np.stack([np.sign(P[:,0])*c*cheek*.8,0*c,c*cheek],1)*(np.arange(len(P))<NS)[:,None]*m[:,None]; return W
def face(i): return np.zeros_like(V0) if i==0 else cached(f'shape_face{i}',lambda:_face(i))
# ── noses: average, button, long and straight, broad, small ──
NOSES={1:{30:(0,.28,-.10),33:(0,.24,.0),32:(0,.24,0),31:(-.10,.20,0),29:(0,.10,-.22),28:(0,.04,-.30),27:(0,0,-.16)},2:{30:(0,-.34,.24),33:(0,-.32,.08),32:(0,-.32,.05),31:(-.06,-.26,0),29:(0,-.10,.30),28:(0,0,.34),27:(0,0,.22)},
       3:{30:(0,-.02,-.12),33:(0,.0,.0),32:(.10,.0,0),31:(.40,.04,.06),29:(0,0,-.16),28:(0,0,-.24),27:(0,0,-.15)},4:{30:(0,.10,-.34),33:(0,.10,-.12),32:(-.05,.10,-.1),31:(-.24,.10,-.05),29:(0,.03,-.26),28:(0,0,-.24),27:(0,0,-.12)}}
def _nose(i):
    d=NOSES[i]; W=warp(d,1.1,.7); P=V0; x,y=np.abs(P[:,0]),P[:,1]; m=np.exp(-(np.maximum(x-1.3,0)/.75)**2)*ss(6.2,4.,y)*ss(-2.05,-1.35,y)*(P[:,2]>8.6)
    if i==3: b=gau(P,(0,1.6,11.6),(1.7,1.8,2)); W[:,0]+=np.sign(P[:,0])*b*.16*np.minimum(x,1); t=gau(P,(0,.35,12.8),(1.2,.8,1.2)); W[:,0]+=np.sign(P[:,0])*t*.20*np.minimum(x,1)
    if i==1: t=gau(P,(0,.7,12.8),(.9,.7,1.2)); W[:,2]+=t*.16; W[:,1]+=t*.06
    if i in(2,4): b=gau(P,(0,1.6,11.8),(1.6,2.2,2)); W[:,0]-=np.sign(P[:,0])*b*.10*np.minimum(x,1)
    return W*m[:,None]*(np.arange(len(P))<NS)[:,None]
def nose(i): return np.zeros_like(V0) if i==0 else cached(f'shape_nose{i}',lambda:_nose(i))
# ── expressions, kept to the part of the face a picture will show ──
def pose(ex,kind):
    """Moves of the face for a set of expression weights; name_L / name_R or both. kind: eye / mouth"""
    D=np.zeros_like(V0)
    for k,w in ex.items():
        for n in ([k] if k in EXN else [k+'_L',k+'_R']): D+=w*EX[EXN.index(n)]
    P=V0; x,y=P[:,0],P[:,1]; skin=np.arange(len(P))<NS
    if kind=='mouth': r=np.sqrt((x/4.6)**2+((y+3.4)/np.where(y>-3.4,2.7,4.4))**2); m=ss(1.18,.55,r)
    else: r=np.sqrt(((np.abs(x)-3.1)/2.9)**2+((y-3.35)/np.where(y>3.35,2.3,2.1))**2); m=ss(1.15,.70,r)
    m=np.where(skin,m,1.); return D*m[:,None]
BASE_=dict(mouthSmile=.34,mouthDimple=.10,cheekSquint=.10)
MOUTHS={0:dict(mouthSmile=.34,mouthDimple=.10),1:dict(mouthSmile=.72,mouthUpperUp=.42,mouthLowerDown=.30,jawOpen=.10,mouthDimple=.15),2:dict(mouthPress=.10),3:dict(mouthFunnel=.55,mouthPucker=.35,jawOpen=.17),4:dict(mouthSmile_L=.78,mouthDimple_L=.35,mouthSmile_R=.06,mouthLeft=.10),
        5:dict(mouthSmile=.45,jawOpen=.19,mouthLowerDown=.20,mouthUpperUp=.10),6:dict(mouthSmile=.88,mouthUpperUp=.42,mouthLowerDown=.35,jawOpen=.25,mouthDimple=.2),7:dict(mouthRollLower=.55,mouthPress=.45,mouthSmile=.32,mouthDimple=.35),8:dict(mouthSmile=.86,mouthUpperUp=.62,mouthLowerDown=.72,mouthDimple=.25),
        9:dict(mouthPucker=.85,mouthFunnel=.18),10:dict(mouthFrown=.80,mouthShrugLower=.35,mouthPress=.15),11:dict(mouthSmile=.55,mouthPress=.55,mouthRollUpper=.40,mouthRollLower=.25,mouthDimple=.45)}
OPEN=(1,3,5,6,8)
SMILES={0:.34,1:.75,4:.45,5:.45,6:1.,7:.35,8:.9,11:.6}
SHUT=dict(eyeBlink=1.)
# eyes: natural, wide, laughing, sleepy, wink, long lashes, squeezed wink, big and bright, winged liner, asleep, gold stars, tired, a blink
EYES=[dict(),dict(eyeWide=.95),dict(eyeBlink=1.,cheekSquint=.75,eyeSquint=.25),dict(eyeBlink=.42,eyeLookDown=.25),dict(eyeBlink_R=1.,cheekSquint_R=.75,eyeSquint_R=.25),dict(eyeWide=.12),dict(eyeBlink_L=1.,cheekSquint_L=1.,eyeSquint_L=.55,browDown_L=.35,cheekSquint_R=.30,eyeSquint_R=.25),dict(eyeWide=.55,eyeLookUp=.12),dict(eyeWide=.05,eyeBlink=.06),dict(eyeBlink=1.),dict(eyeWide=.20),dict(eyeBlink=.24,eyeSquint=.12),dict(eyeBlink=1.)]
EYEK=[dict(),dict(),dict(shut=1),dict(gaze=(0,-9)),dict(shutR=1),dict(look=1.45,up=1.15,dens=1.5),dict(shutL=1),dict(iris=1.10,gaze=(0,4),look=1.1,spark=1),dict(look=1.35,up=1.1,dens=1.4,liner=1),dict(shut=1,look=1.25,dens=1.3),dict(look=1.1,stars=1),dict(age=.75),dict(shut=1)]
def blinkof(k,q): e=EYES[k]; return e.get('eyeBlink',0)+e.get('eyeBlink_'+('L' if V0[21451,0]*q>0 else 'R'),0)
# ── brows: soft arch, thick and straight, thin and high, angry, straight, one raised, worried ──
BROWK=[dict(w=.37,arch=-.05,dens=1.15,tail=.95),dict(w=.50,arch=-.30,dens=1.6,ln=.74,tail=.95),dict(w=.23,arch=.28,dens=.95,ln=.50,rise=.24,tail=.98),dict(w=.42,arch=-.12,dens=1.3,tilt=-.95,rise=-.10,tail=.95),dict(w=.45,arch=-.42,dens=1.45,ln=.70,tail=.93),(dict(w=.38,arch=-.12,dens=1.2,rise=-.10,tail=.95),dict(w=.38,arch=.42,dens=1.2,rise=.46,tail=.95)),dict(w=.38,arch=-.20,dens=1.2,tilt=1.0,rise=.06,tail=.95)]
def browk(k,q,b=0):
    d=BROWK[k]; d=dict(d if isinstance(d,dict) else d[0 if q<0 else 1])
    if b==1: d['w']*=.88; d['dens']*=.92; d['rise']=d.get('rise',0)+.08
    if b==2: d['w']*=1.18; d['dens']*=1.15; d['rise']=d.get('rise',0)-.10
    return d
# ── eye make-up and stickers ──
def lidline(V,q,up=True,n=90):
    ids,_=lid_loop(q); lp=closed(V[ids],600); xi=q*(lp[:,0]-lp[:,0].mean()); a,b=np.argmin(xi),np.argmax(xi); i,j=sorted((a,b)); A,B=lp[i:j+1],np.vstack([lp[j:],lp[:i+1]]); c=A if (A[:,1].mean()>B[:,1].mean())==up else B; c=c if q*c[0,0]<q*c[-1,0] else c[::-1]; return curve(c[np.linspace(0,len(c)-1,24).astype(int)],n)
def liner(V,surf,q,mat):
    """A drawn line along the upper lashes that ends in a wing."""
    c=lidline(V,q); e=c[-1]; d=unit(np.array([q*1.,.62,-.55])); w=np.array([e+d*t+np.array([0,.10*(t/.8)**2,0]) for t in np.linspace(.03,.84,24)]); c=np.vstack([c[40:],w]); n=len(c); s=np.linspace(0,1,n); th=np.interp(s,[0,.35,.62,.72,.85,1],[.01,.07,.16,.175,.12,.004]); up=np.array([0,1.,0]); T=unit(np.gradient(c,axis=0)); U=unit(up-(T@up)[:,None]*T); A=world(c-U*.012); B=world(c+U*th[:,None]); M_=(A+B)/2; R=[]
    for P in(A,M_,B):                                       # onto the skin one sees from the front, not the inside of the lid
        r=[]
        for i,a in enumerate(P):
            h,m=surf.ray((a[0],a[1]-1.2,a[2]),(0,1,0))
            if h is None: h,m=[v[0] for v in surf.near(a[None])]
            r.append(h+m*.012+np.array([0,-np.interp(s[i],[.5,.75],[.022,.075]),0]))
        R.append(np.array(r))
    F=[(k*n+i,k*n+i+1,(k+1)*n+i+1,(k+1)*n+i) for k in range(2) for i in range(n-1)]; return solid('liner',np.vstack(R),F,mat)
def stars(V,surf,mat):
    out=[]
    for q in(-1,1):
        for x,y,r in((5.35,2.45,.34),(4.45,1.55,.26),(6.15,3.55,.22)):
            p,nn=surf.near(world(np.array([[q*x,y,9.]]))); p,nn=p[0],nn[0]; nn=unit(nn+np.array([0,-1.3,.1])); a=unit(np.cross(nn,[0,0,1.])); b=np.cross(nn,a); th=np.pi/2+2*np.pi*np.arange(10)/10+.2*q*x; R=np.where(np.arange(10)%2==0,r,r*.46); ring=p+(np.cos(th)*R)[:,None]*a-(np.sin(th)*R)[:,None]*b; V_=np.vstack([ring+nn*.03,ring*.9+p*.1+nn*.075,(p+nn*.13)[None]]); F=[(i,(i+1)%10,10+(i+1)%10,10+i) for i in range(10)]+[(10+i,10+(i+1)%10,20) for i in range(10)]; out.append(solid('star',V_,F,mat,False))
    return out
if __name__=='__main__':
    for i in range(1,7): f=face(i); print('face',i,'chin',np.round(f[LM[8]],2),'jaw',np.round(f[LM[12]],2),np.round(f[LM[13]],2),'lip',np.round(np.abs(f[LM[48]]).max(),3))
    for i in range(1,5): f=nose(i); print('nose',i,'tip',np.round(f[LM[30]],2),'wing',np.round(f[LM[35]],2),'lip',np.round(np.abs(f[LM[51]]).max(),3))
