"""Rendered parts → the app's sprites.  python3 pack.py <bake folder> <assets/avatar folder>
Skin pictures are ordinary pictures of one skin tone; hair and cloth pictures hold three greys (red: dyed black, green: middle, blue: pale).
tints.txt has the 3 × 4 colour matrix that turns them into every skin, hair and cloth colour in the app."""
import sys,os,glob,shutil,json,numpy as np,cv2
from PIL import Image
B,D=sys.argv[1],sys.argv[2]; PX=720; RHO=np.array([.022,.22,.72]); TB=2; EXPO=1.55; HERE=os.path.dirname(os.path.abspath(__file__))
SKIN=['#FFE0C7','#F6CBA5','#E8B184','#D39A68','#B57A4E','#94603B','#6F452A','#4E301E','#FFEBDD','#C68B5E','#E2A77F','#3A2216']
HAIR=['#1E1B1A','#3B2A20','#6B4423','#A5652D','#D9B26F','#EDE0C4','#9C9AA0','#C0485A','#4A74C0','#8A63C9','#C9BFA4','#B5562A','#F2A7C3','#3FA6A0','#E4E6EA','#6E1F33']
OUTFIT=['#E8A04C','#8FB39A','#D2553F','#6C4F8C','#2F4A6D','#2A2832','#EDE6DA','#3E8E8A','#D98BA3','#C9A227','#4F8FD6','#7A1E3A','#5C7A3A','#F0A070','#9A7FD6','#8A94A6','#1C6E9A','#F6C76A']
CLOTH=['#2A2832','#6B4423','#8A5A3A','#C9A227','#E8C98A','#EDE6DA','#8A94A6','#D2553F','#2F4A6D','#6C4F8C','#D9CDB4','#B5562A','#D98BA3','#3E8E8A','#F4F1EA','#7A1E3A']
EYE=['#1B1A20','#6B4226','#8A7A3A','#3F8A5A','#3F74B8','#7E8A96']
s8=lambda h:np.array([int(h[i:i+2],16)/255 for i in(1,3,5)])
lin=lambda c:np.where(c<=.04045,c/12.92,((np.maximum(c,1e-6)+.055)/1.055)**2.4)
def soft(x,a=.42): return np.where(x<a,x,a+(1-a)*(1-np.exp(-(np.maximum(x,a)-a)/(1-a))))
def disp(y): y=np.clip(y,0,1); y=np.where(y<=.0031308,y*12.92,1.055*np.maximum(y,1e-6)**(1/2.4)-.055); return np.clip(y-.032*np.sin(2*np.pi*y),0,1)
def grade(c): x=np.clip(np.asarray(c,np.float32)*EXPO,0,None); Y=(x*np.float32([.2126,.7152,.0722])).sum(-1,keepdims=True); return disp(.62*soft(x)+.38*np.clip(x*soft(Y)/np.maximum(Y,1e-5),0,1.05)).astype(np.float32)
def gray(c): x=np.clip(np.asarray(c,np.float32)*EXPO,0,None); return disp(soft(x)).astype(np.float32)            # one channel at a time
def ss(a,b,x): t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)
G=lambda a,s:cv2.GaussianBlur(np.asarray(a,np.float32),(0,0),s) if s>0 else np.asarray(a,np.float32)
def raw(n): z=np.load(f'{B}/{n}.npz'); return z['c'].astype(np.float32),(z['a']/65535.).astype(np.float32),tuple(int(v) for v in z['o'])
def has(n): return os.path.exists(f'{B}/{n}.npz')
def full(n): c,a,o=raw(n); A=np.zeros((PX,PX),np.float32); A[o[1]:o[1]+a.shape[0],o[0]:o[0]+a.shape[1]]=a; return A
def place(x,o,ch=None): A=np.zeros((PX,PX) if x.ndim==2 else (PX,PX,x.shape[2]),np.float32); A[o[1]:o[1]+x.shape[0],o[0]:o[0]+x.shape[1]]=x; return A
for t in('l','s'): shutil.rmtree(f'{D}/{t}',ignore_errors=True); os.makedirs(f'{D}/{t}')
idx=[]; tot=dict(l=0,s=0); SZ={}
def bleed(rgb,a):
    """Colour carried past the edge, so scaling and lossy blocks never mix in black."""
    m=(a>.03).astype(np.float32); out=rgb*m[...,None]; got=m.copy()
    for s in(1.2,3,8,24):
        w=G(m,s); f=G(rgb*m[...,None],s)/np.maximum(w,1e-4)[...,None]; k=(got==0)&(w>2e-3); out[k]=f[k]; got[k]=1
    if (got==0).any(): out[got==0]=(rgb*m[...,None]).sum((0,1))/max(1,m.sum())
    return out
def webp(rgb,a,path,q,aq): Image.fromarray((np.dstack([np.clip(rgb,0,1),np.clip(a,0,1)])*255+.5).astype(np.uint8),'RGBA').save(path,'WEBP',quality=q,method=6,use_sharp_yuv=True,alpha_quality=aq,exact=False); return os.path.getsize(path)
def put(name,rgb,a,tiers='ls',q=82,aq=88,grid=6,sq=None,ox=0):
    """rgb, a on the whole sheet (ox: how far its left edge lies outside the usual one)"""
    ys,xs=np.where(a>.012)
    if not len(ys): print('empty',name); return
    x0,y0=[int(v)//grid*grid for v in(max(0,xs.min()-2),max(0,ys.min()-2))]; x1,y1=[min(m,-(-int(v)//grid)*grid) for v,m in((xs.max()+3,a.shape[1]),(ys.max()+3,a.shape[0]))]; al=a[y0:y1,x0:x1]; al=np.where(al<.012,0,al); r=bleed(rgb[y0:y1,x0:x1],al); n=0
    if 'l' in tiers: v=webp(r,al,f'{D}/l/{name}.webp',q,aq); tot['l']+=v; n+=v
    if 's' in tiers:
        k=3; w,h=(x1-x0)//k,(y1-y0)//k; pm=cv2.resize(np.dstack([r*al[...,None],al]).astype(np.float32),(w,h),interpolation=cv2.INTER_AREA); sa=pm[...,3]; pl=cv2.resize(r.astype(np.float32),(w,h),interpolation=cv2.INTER_AREA); sr=np.where((sa>.02)[...,None],pm[...,:3]/np.maximum(sa,1e-3)[...,None],pl); v=webp(sr,sa,f'{D}/s/{name}.webp',sq or min(94,q+6),min(100,aq+4)); tot['s']+=v; n+=v
    idx.append(f'{name} {tiers} {x0+ox} {y0} {x1-x0} {y1-y0}'); SZ[name]=n
tints=[]
def fit(X,Y,ridge=.0,w=None):
    """3×4 matrix M: Y ≈ M·[X,1]"""
    A=np.c_[X,np.ones(len(X))]; W=np.ones(len(X)) if w is None else w; H=(A*W[:,None]).T@A+ridge*len(X)*np.diag([1,1,1,.02]); P=np.zeros((3,4)); P[:,:3]=0
    return np.linalg.solve(H,(A*W[:,None]).T@Y).T
def tint(kind,i,M): tints.append(f'{kind} {i} '+' '.join(f'{v:.4f}' for v in np.asarray(M).ravel()))
# ── skin: from the stored tone to every other ──
def train(n): z=np.load(f'{B}/{n}.npz'); return grade(z['c'].astype(np.float32)),(z['a']/65535.)
SK=[]
if has('tr_skin0_1'):
    X=[];m=[]
    for b in(1,2): c,a=train(f'tr_skin{TB}_{b}'); m.append(a>.995); X.append(c[m[-1]])
    X=np.concatenate(X); E=[]
    for t in range(12):
        Y=np.concatenate([train(f'tr_skin{t}_{b}')[0][m[i]] for i,b in enumerate((1,2))]); M=fit(X,Y,2e-4); e=np.abs(X@M[:,:3].T+M[:,3]-Y); E.append((e.mean()*255,np.percentile(e,99)*255)); SK.append(M); 
        h,h2={5:(.05,.02),6:(.14,.10),7:(.32,.20),11:(1.15,.55)}.get(t,(0,0)); M=np.array([[1,0,0],[-h2,1+h2,0],[-h,0,1+h]])@M; SK[-1]=M; tint('skin',t,M)          # deep skin stays warm; its highlights stay neutral
    print('skin error /255 mean, worst 1%:',' '.join(f'{a:.1f}/{b:.0f}' for a,b in E))
# ── hair and cloth: brightness of the three greys mixed to any reflectance ──
def mixer(R,targets):
    """R: n×3 stored greys; targets: list of (rho, n) → smooth functions of log rho"""
    K=[]; r=[]
    for v,y in targets: K.append(fit(R,np.stack([y]*3,1),1e-4)[0]); r.append(np.log(v))
    K=np.array(K); r=np.array(r); mean=np.array([(R@k[:3]+k[3]).mean() for k in K]); return (lambda v:np.array([np.interp(np.log(np.clip(v,1e-4,1)),r,K[:,j]) for j in range(4)])),mean,np.exp(r)
def colour(mix,mean,rho,want,floor=.42):
    """matrix whose average picture has the wanted colour"""
    M=np.stack([mix(np.exp(np.interp(w,mean,np.log(rho)))) for w in want]); k=np.array([w/mean[0] if w<mean[0] else min(1.16,w/mean[-1]) if w>mean[-1] else 1. for w in want]); return M*np.maximum(k,floor)[:,None]         # darker or paler than anything rendered: the nearest one, scaled
if has('tr_hair13_0'):
    n=len(glob.glob(f'{B}/tr_hair13_*.npz')); Z={(k,i):np.load(f'{B}/tr_hair{k}_{i}.npz') for k in(13,2,4) for i in range(n)}; V=[float(Z[13,i]['v']) for i in range(n)]; M={k:Z[k,0]['a']>62000 for k in(13,2,4)}; Y=[np.concatenate([gray(Z[k,i]['c'].astype(np.float32).mean(-1))[M[k]] for k in(13,2,4)]) for i in range(n)]; at=lambda v:np.stack([Y[j] for j in [int(np.argmin(np.abs(np.array(V)-v)))]])[0]; R=np.stack([at(v) for v in RHO],1); HM=mixer(R,list(zip(V,Y))); er=[np.abs(R@HM[0](v)[:3]+HM[0](v)[3]-y).mean()*255 for v,y in zip(V,Y)]; print('hair error /255:',' '.join(f'{e:.1f}' for e in er)); print('hair average by reflectance:',' '.join(f'{v:.3f}:{m*255:.0f}' for v,m in zip(V,HM[1])))
    for i,h in enumerate(HAIR): tint('hair',i,colour(*HM,np.clip(s8(h)*.98+.0,0,.97)))
tops=[n[:-4] for n in sorted(os.listdir(B)) if n.startswith('top') and n[3].isdigit() and n.endswith('.npz')]
if tops:
    P=[]
    for n in tops[:8]: c,a,_=raw(n); q=c[a>.995]; P.append(q[np.random.default_rng(0).choice(len(q),min(len(q),12000),replace=False)])
    P=np.concatenate(P); R=gray(P); rs=np.array([.008,.015,.022,.05,.10,.16,.22,.35,.50,.72,.85]); L=[np.stack([np.interp(r,RHO,[0,1,2]) for r in [v]])[0] for v in rs]
    def at(v):                                              # light between the three measured cloths: a smooth curve through them
        x0,x1,x2=RHO; return P[:,0]*(v-x1)*(v-x2)/((x0-x1)*(x0-x2))+P[:,1]*(v-x0)*(v-x2)/((x1-x0)*(x1-x2))+P[:,2]*(v-x0)*(v-x1)/((x2-x0)*(x2-x1))
    CM=mixer(R,[(v,gray(at(v))) for v in rs]); print('cloth error /255:',' '.join(f'{np.abs(R@CM[0](v)[:3]+CM[0](v)[3]-gray(at(v))).mean()*255:.1f}' for v in rs))
    for i,h in enumerate(OUTFIT): tint('cloth',i,colour(*CM,np.clip(s8(h)*.97,0,.95)))
    for i,h in enumerate(CLOTH): tint('scarf',i,colour(*CM,np.clip(s8(h)*.97,0,.95)))
# ── sprites ──
IRISMEAN=.6
if has('eye0_0n'):
    N_,a_,_=raw('eye0_0n'); I_,_,_=raw('eye0_0i'); d_=np.clip((I_-N_).mean(-1),0,None)/.22; g_=gray(d_*.30); IRISMEAN=float(np.percentile(g_[(d_>.05)&(a_>.9)],62)); print('iris brightness',round(IRISMEAN,3))
names=[n[:-4] for n in sorted(os.listdir(B)) if n.endswith('.npz') and not n.startswith(('tr_','base_'))]
heads=[n for n in names if n.startswith('head')]; HA={n:full(n) for n in heads}
TOPCOVER={}
for b in range(3):                                           # chest that every garment hides need not be in the picture
    L=[full(n) for n in names if n.startswith('top') and n[3].isdigit() and n.endswith(f'_{b}')]
    L=[np.maximum(x,full(n.replace('top','extra')) if has(n.replace('top','extra')) else 0) for x,n in zip(L,[n for n in names if n.startswith('top') and n[3].isdigit() and n.endswith(f'_{b}')])]
    if L: TOPCOVER[b]=cv2.erode((np.min(L,0)>.98).astype(np.uint8),np.ones((25,25),np.uint8))
def edge(shape,w): h,W=shape; y=np.minimum(np.arange(h),np.arange(h)[::-1])[:,None]; x=np.minimum(np.arange(W),np.arange(W)[::-1])[None]; return ss(0,w,np.minimum(y,x))
def changed(n,base,lo=.010,hi=.030,grow=7,soft_=4.):
    """Where a feature changes the plain face: only that is kept, with soft edges, so it sits on any head."""
    c,a,o=raw(n); p,pa,_=raw(base); g=grade(c); d=np.abs(g-grade(p)).max(-1)*np.minimum(a,pa); w=ss(lo,hi,G(d,1.6)); w=cv2.dilate(w.astype(np.float32),cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(2*grow+1,2*grow+1))); w=cv2.morphologyEx(w,cv2.MORPH_CLOSE,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(25,25))); w=np.clip(G(w,soft_)*1.06-.03,0,1)*edge(w.shape,18)*(a>.5); return place(g,o),place(w,o)
PAD=36
def slope(A):
    """How steeply the shoulders fall at the left and the right edge of the sheet, px per px."""
    y=lambda x:float(np.argmax(A[:,x]>.5)); return max(0.,(y(1)-y(37))/36),max(0.,(y(PX-2)-y(PX-38))/36)
def wider(g,A,sl):
    """Shoulders carried on past the edge of the sheet, for slim people, who are drawn narrower."""
    k=np.arange(PAD+PX+PAD,dtype=np.float32)-PAD; mx=np.where(k<0,-k*.3,np.where(k>PX-1,PX-1-(k-PX+1)*.3,k)); dy=np.where(k<0,-k*1.3*sl[0],np.where(k>PX-1,(k-PX+1)*1.3*sl[1],0)); mx=np.tile(mx.astype(np.float32),(PX,1)); my=(np.arange(PX,dtype=np.float32)[:,None]-dy[None]).astype(np.float32); f=lambda v:cv2.remap(v.astype(np.float32),mx,my,cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE); return f(g),f(A)
def specks(a,least=140):
    k,lab,st,_=cv2.connectedComponentsWithStats((a>.12).astype(np.uint8),connectivity=8); big=np.isin(lab,[0]+[i for i in range(1,k) if st[i,4]>least]); return np.where(big,a,0)
def filled(a,most=150):
    """Pinholes in a bun or a curl, where the backdrop would shine through the head."""
    k,lab,st,_=cv2.connectedComponentsWithStats((a<.55).astype(np.uint8),connectivity=4); near=G((a>.8).astype(np.float32),5.); out=a.copy()
    for i in range(1,k):
        if st[i,4]<most:
            m=lab==i
            if near[m].mean()>.62: out[m]=np.maximum(out[m],.97)
    return out
geo=json.load(open(HERE+'/geo.json'))
HOLD=np.max([HA[n] for n in heads],0) if heads else np.zeros((PX,PX),np.float32); INNER=cv2.erode((np.min([HA[n] for n in heads],0)>.98).astype(np.uint8),cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(33,33))) if heads else np.zeros((PX,PX),np.uint8)
for n in names:
    if n.startswith('sh_'):
        z=np.load(f'{B}/{n}.npz'); k=z['k'].astype(np.float32); a=z['a']/65535.; w=(a>.6).astype(np.float32); k=np.where(w>0,k,1.); q=G(k*w,1.1)/np.maximum(G(w,1.1),1e-3); far=G(k*w,6.)/np.maximum(G(w,6.),1e-3); k=np.where(G(w,1.1)>.25,q,np.where(G(w,6.)>.02,far,1.)); al=(1-np.clip(k,0,1)**.50)*np.clip(G(w,4.)*3.,0,1); al=np.clip((al-.03)*1.03,0,.80); al=cv2.resize(al.astype(np.float32),(PX,PX),interpolation=cv2.INTER_CUBIC); al=np.clip(al,0,1); al[al<.02]=0; put(n,np.zeros((PX,PX,3),np.float32),G(al,1.6),'s',40,92,sq=30); continue
    if n.startswith('head'):
        c,a,o=raw(n); b=int(n[-1]); A=place(a,o); cov=TOPCOVER.get(b); 
        if cov is not None: A=A*(1-G(cov.astype(np.float32),2.))
        put(n,place(grade(c),o),A,q=84); continue
    if n.startswith('nose'): g,w=changed(n,'base_nose'); put(n,g,w,q=84); continue
    if n.startswith('mouth'): g,w=changed(n,'base_mouth'); put(n,g,w,q=84); continue
    if n.startswith('lid'): g,w=changed(n,'base_eye'); put(n,g,w,q=84); continue
    if n=='freckles':
        c,a,o=raw(n); p,_,_=raw('base_freckles'); r=np.clip(grade(c)[...,2]/np.maximum(grade(p)[...,2],.02),0,1); al=np.clip((1-r)*2.1-.06,0,.62)*edge(r.shape,20); put(n,np.zeros((PX,PX,3),np.float32),place(al.astype(np.float32),o),q=40,aq=70); continue
    if n.startswith('eye'):
        if n.endswith('i'): continue
        k=n[:-1]; N_,a,o=raw(k+'n'); I,_,_=raw(k+'i'); d=np.clip((I-N_).mean(-1),0,None)/.22; gn=grade(N_); base=gn[...,1]; X=[];Y=[]; irisG=np.clip(gray(d*.30),0,1); red=np.clip(gn[...,0]-gn[...,1],0,1)*3.
        put(k,place(np.stack([base,irisG,red],-1),o),place(a,o),q=88,aq=92); continue
    if n.startswith(('brow','beard','hair','back')):
        c,a,o=raw(n); a=a if n=='beard1' else specks(a,60 if n[0]=='b' and n[1]!='a' else 140); a=filled(a) if n[:4] in('hair','back') else a; g=place(gray(c),o); A=place(a,o)
        if n.startswith('back'):                            # only what shows between a face or neck and the hair in front of it
            F=full('hair'+n[4:]) if has('hair'+n[4:]) else 0; ring=cv2.dilate((HOLD>.02).astype(np.uint8),cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(15,15))); A=A*G(ring.astype(np.float32),2.)*(1-G(INNER.astype(np.float32),2.))
        put(n,g,A,q=70 if n[:2]!='br' else 80,aq=70 if n.startswith('hair') else 60 if n.startswith('back') else 80); continue
    if n.startswith(('top',)) or n in('hat7','hat8','hat11','hatback7','hatback11'):
        c,a,o=raw(n); g=place(gray(c),o); A=place(a,o)
        if n.startswith('topb'):                             # the inside of the collar behind the neck
            t=full('top'+n[4:]); A=A*(cv2.dilate((HA.get(f'head0_{n[-1]}',HOLD)>.02).astype(np.uint8),np.ones((9,9),np.uint8)))*(np.arange(PX)[:,None]<geo['collar'][int(n[-1])]); 
        if n.startswith('top') and n[3]!='b': g,A=wider(g,A,slope(A)); put(n,g,A,q=78,aq=85,ox=-PAD); continue
        put(n,g,A,q=78,aq=85); continue
    c,a,o=raw(n)
    if n.startswith('extra7'): g,A=wider(place(grade(c),o),place(a,o),slope(full('top'+n[5:]))); put(n,g,A,q=84,aq=90,ox=-PAD); continue
    put(n,place(grade(c),o),place(a,o),q=84,aq=90)
# deep skin catches the light more than a recoloured picture of light skin shows: the difference, once
if has('tr_shine') and SK and 'head0_0' in names:
    L_=np.array([.30,.59,.11],np.float32); z=np.load(f'{B}/tr_shine.npz'); Y=grade(z['c'].astype(np.float32))@L_; c,a,_=raw('head0_0'); f=lambda X,t:(X@SK[t][:,:3].T+SK[t][:,3])@L_; p=f(grade(c),11); ok=(np.minimum(a,z['a']/65535.)>.99); E_=full('eye0_0n')>.2; ok&=cv2.dilate(E_.astype(np.uint8),np.ones((9,9),np.uint8))==0; r=np.clip(Y-p-.012,0,1)*ok; w=G(ok.astype(np.float32),2.5); r=G(r,2.0)*np.clip(w*2-1,0,1); al=np.clip(r/np.maximum(1-p,.2)*1.15,0,.5); al*=(1-ss(575,615,np.arange(PX))[:,None]); put('shine',np.ones((PX,PX,3),np.float32)*[1.,.95,.89],al.astype(np.float32),'s',50,88)
    q=[]
    for t in(4,5,6,7,11):
        s=[]
        for b in(1,2): X,a1=train(f'tr_skin{TB}_{b}'); T,a2=train(f'tr_skin{t}_{b}'); m=(np.minimum(a1,a2)>.995); m[270:]=False; s.append(np.clip(T@L_-f(X,t)-.012,0,1)[m])
        q.append(np.concatenate(s))
    print('shine by tone:',' '.join(f'{t}:{float((v*q[-1]).sum()/(q[-1]**2).sum()):.2f}' for t,v in zip((4,5,6,7,11),q)))
# irises: what to add for each eye colour
IRIS=[(.165,.095,.058),(.30,.175,.10),(.34,.275,.145),(.235,.325,.215),(.235,.335,.445),(.345,.38,.405)]          # as eyes look, calmer than the swatches
for i,t in enumerate(IRIS): M=np.zeros((3,4)); M[:,0]=[1.,1.,1.]; M[0,2]=.24; M[2,2]=-.08; M[:,1]=np.array(t)/IRISMEAN; tint('iris',i,M)
# hats flatten the hair they sit on
xs=np.arange(PX); BLK=np.zeros((PX,PX,3),np.float32)
for k in(1,2,5,6):
    if f'hat{k}' not in names: continue
    A=full(f'hat{k}')>.5; cols=np.where(A.any(0))[0]; yb=np.zeros(PX); 
    for x in cols: yb[x]=np.where(A[:,x])[0].max()
    lo,hi=geo['hatwidth'][str(k)]; cols=cols[(cols>=lo)&(cols<=hi)]; a0,a1=cols.min()+2,cols.max()-2; e0,e1=yb[a0:a0+26].max(),yb[a1-26:a1].max(); yb=cv2.blur(cv2.dilate(yb.astype(np.float32)[None],np.ones((1,31))),(21,1))[0]; yc=np.where(xs<a0,e0-15+np.minimum((a0-xs)**2/85.,44),np.where(xs>a1,e1-15+np.minimum((xs-a1)**2/85.,44),yb-9)); yc=cv2.GaussianBlur(yc.astype(np.float32)[None],(0,0),3)[0]; w=np.where((xs<a0-2)|(xs>a1+2),5.,2.5); put(f'cut{k}',BLK,ss(1.,-1.,(np.arange(PX)[:,None]-yc[None])/w[None]).astype(np.float32),'s',50,70)
for k in(7,11):
    if f'hat{k}' not in names: continue
    H=(full(f'hat{k}')>.5).astype(np.uint8); ys,xs_=np.where(H); inside=np.zeros_like(H); cx=PX//2                    # what shows through the opening
    for y in range(PX):
        q=np.where(H[y])[0]; l=q[q<cx]; r=q[q>=cx]
        if len(l) and len(r) and not H[y,cx]: inside[y,l.max():r.min()+1]=1
    M=1-G(cv2.dilate(inside,np.ones((5,5),np.uint8)).astype(np.float32),1.); 
    if k==7: M=M*(1-H)*0+(1-np.clip(G(cv2.dilate(np.maximum(inside,H),np.ones((3,3),np.uint8)).astype(np.float32),1.),0,1)); M[int(geo['earlow']):]=0
    put(f'cut{k}',BLK,M.astype(np.float32),'s',50,70)
for k,p in geo['lips'].items():                              # beards make room for a mouth that moves
    M=np.zeros((PX,PX),np.uint8); cv2.fillPoly(M,[np.round(np.array(p)*16).astype(np.int32)],255,cv2.LINE_AA,4); put(f'gap{k}',BLK,np.clip(G(cv2.dilate(M,np.ones((3,3),np.uint8))/255.,1.2),0,1),'s',50,70)
open(f'{D}/index.txt','w').write('\n'.join(sorted(idx))+'\n'); open(f'{D}/tints.txt','w').write('\n'.join(tints)+'\n'); shutil.copy(HERE+'/faces.txt',D+'/faces.txt')
print(len(idx),'sprites',{k:round(v/1024) for k,v in tot.items()},'KB'); g={}
for k,v in SZ.items(): p=k.rstrip('0123456789_'); g[p]=g.get(p,0)+v
print({k:round(v/1024) for k,v in sorted(g.items(),key=lambda x:-x[1])})
