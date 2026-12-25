"""Builds and face shapes on one shared skull: small, believable moves of the scan model, only below the brow and in front of the ears."""
from skin import *
MIR=[16,15,14,13,12,11,10,9,8,7,6,5,4,3,2,1,0,26,25,24,23,22,21,20,19,18,17,27,28,29,30,35,34,33,32,31,45,44,43,42,47,46,39,38,37,36,41,40,54,53,52,51,50,49,48,59,58,57,56,55,64,63,62,61,60,67,66,65]
def moves(d):
    """{landmark: (out, up[, forward])} for one side, mirrored → 68×3"""
    D=np.zeros((68,3)); on=np.zeros(68,bool)
    for i,v in d.items():
        v=(list(v)+[0,0,0])[:3]; s=np.sign(V0[LM[i]][0]) if abs(V0[LM[i]][0])>.05 else 0
        D[i]=[v[0]*s,v[1],v[2]]; j=MIR[i]; D[j]=[-v[0]*s,v[1],v[2]]; on[i]=on[j]=True
    return D,on
def lowmask(P):
    """1 on the front of the face, 0 on the skull, ears and the back of the neck"""
    x,y,z=P.T; return ss(8.2,5.4,y)*ss(1.6,4.6,z+.25*np.clip(-2-y,0,4))*ss(-15,-9.5,y)
def warp(d,lam=.7,share=1.):
    """Moves the landmarks: first as far as real faces do it (scan modes), the rest smoothly."""
    from fit import fit; from scipy.interpolate import RBFInterpolator
    D,on=moves(d); w=np.where(on,1.,.35); c=fit(D[:,:2]*share,lam,w); R=np.einsum('i,ijk->jk',c,ID[:]); m=lowmask(V0); R*=m[:,None]; R=(R+R[mirror()]*[-1,1,1])/2
    left=D-R[LM]; left[~on]*=.0; A=V0[LM]; anc=np.array([[0,13,8],[6,11,4],[-6,11,4],[8,4,1],[-8,4,1],[0,8.5,10],[5,8,8],[-5,8,8],[0,-13,4],[7,-13,2],[-7,-13,2],[0,0,-9],[6,-5,-4],[-6,-5,-4]],float); X=np.vstack([A,anc]); Y=np.vstack([left,np.zeros((len(anc),3))]); keep=np.ones(len(X),bool); f=RBFInterpolator(X[keep],Y[keep],kernel='linear',smoothing=.4); return R+f(V0)*m[:,None]
_mir=None
def mirror():
    global _mir
    if _mir is None: _,_mir=cKDTree(V0).query(V0*[-1,1,1])
    return _mir
FEM={8:(0,.20),7:(-.24,.20),6:(-.50,.20),5:(-.60,.16),4:(-.52,.10),3:(-.36,.04),2:(-.18,0),1:(-.05,0),
     24:(0,.16,-.12),23:(0,.16,-.15),22:(0,.08,-.15),25:(.04,.20),26:(.05,.14), 43:(0,.06),44:(.02,.08),45:(.07,.05),46:(.02,-.05),47:(0,-.04),
     30:(0,.07,-.18),33:(0,.06),35:(-.13,.06),34:(-.05,.06),27:(0,0,-.15),28:(0,0,-.14),51:(0,.08,.08),52:(0,.09,.07),50:(0,.09,.07),53:(0,.05,.04),57:(0,-.08,.12),56:(0,-.08,.09),58:(0,-.08,.09),55:(0,-.04,.05),54:(-.05,.02)}
MASC={8:(0,-.34,.10),7:(.22,-.32,.08),6:(.40,-.26),5:(.42,-.18),4:(.36,-.08),3:(.24,0),2:(.11,0),1:(.03,0),
      24:(0,-.13,.18),23:(0,-.14,.24),22:(0,-.12,.24),25:(0,-.10,.10),26:(0,-.05), 43:(0,-.02),44:(0,-.02),46:(0,.0),47:(0,.0),
      30:(0,-.10,.16),33:(0,-.06),35:(.12,-.05),34:(.04,-.05),27:(0,0,.18),28:(0,0,.15),29:(0,0,.12),51:(0,-.04),52:(0,-.05),50:(0,-.05),57:(0,.03),56:(0,.03),58:(0,.03),54:(.08,0)}
_c={}
def build(k):
    """0 neutral, 1 feminine, 2 masculine"""
    p=f'{HERE}/cache/build_{k}.npy'
    if k not in _c and os.path.exists(p): _c[k]=np.load(p).astype(np.float64)
    if k not in _c:
        d=np.zeros_like(V0) if k==0 else warp(FEM if k==1 else MASC); x,y,z=V0.T; w=({0:.95,1:.86,2:1.05}[k]-1)*ss(-4.2,-8.2,y+.35*np.clip(z-2,0,9)*0)*ss(-17,-12.,y); w=np.where(np.arange(len(V0))<NS,w,0)*ss(9.,6.,z-1.2*np.clip(-7-y,0,3)*0); d=d+np.stack([x*w,0*w,(z-.3)*w],1); _c[k]=d; np.save(p,d.astype(np.float32))
    return _c[k]
SMILE=dict(mouthSmile=.30,cheekSquint=.12,eyeWide=.10,mouthDimple=.06)
def person(b=0,ex=SMILE,extra=None):
    V=shape(None,ex)+build(b); return V if extra is None else V+extra
# ── fine modelling the averaged scan has lost: lid fold, tear trough, wing of the nose, smile line ──
def seg(P2,pts):
    """distance and place (0…1) of 2-D points to a smooth curve"""
    c=curve(pts,240); d,i=cKDTree(c).query(P2); tg=np.gradient(c,axis=0); nx=np.stack([-tg[:,1],tg[:,0]],1); nx/=np.linalg.norm(nx,axis=1)[:,None]; return d*np.sign(((P2-c[i])*nx[i]).sum(1)),i/239.
def relief(C,b=0,smile=.3,age=0.,fold=1.):
    """How far each point moves along its normal (cm); C are canonical positions."""
    x,y,z=C.T; X=np.stack([np.abs(x),y],1); f=z>5; h=np.zeros(len(C)); g=lambda d,w:np.exp(-(d/w)**2); end=lambda u,a,b_:ss(0,a,u)*ss(1,b_,u)
    eye=f&(y>1.2)&(y<6)&(np.abs(x)<6); q=X[eye]; e=np.zeros(eye.sum())
    d,u=seg(q,[(1.80,3.50),(2.20,3.98),(2.85,4.34),(3.65,4.38),(4.35,4.05),(4.95,3.45)]); k=end(u,.16,.86)*fold; e+=k*(-.075*g(d,.055)+.050*g(d-.17,.15)-.020*g(d+.14,.10))
    d,u=seg(q,[(1.75,2.95),(2.15,2.52),(2.85,2.20),(3.60,2.16),(4.25,2.36)]); k=end(u,.25,.45); e+=k*(-(.030+.05*age)*g(d,.11)+(.022+.05*age)*g(d-.24,.16))
    h[eye]=e; low=f&(y<2.2)&(y>-5)&(np.abs(x)<5); q=X[low]; e=np.zeros(low.sum())
    d,u=seg(q,[(1.42,.95),(1.72,.40),(1.86,-.25),(1.66,-.85),(1.30,-1.12)]); e+=end(u,.30,.80)*(-.055*g(d,.085))
    d,u=seg(q,[(1.92,-.05),(2.35,-.95),(2.85,-1.95),(3.15,-3.0)]); e+=end(u,.25,.55)*(-(.022+.012*smile+.09*age)*g(d,.17)+(.02+.02*smile+.05*age)*g(d+.34,.28))
    d,u=seg(q,[(2.62,-3.30),(2.72,-3.62),(2.66,-4.0)]); e+=-(.03+.02*smile)*g(d,.12)*end(u,.4,.6)
    h[low]+=e; return h
def finish(o,b=0,smile=.3,age=0.,fold=1.,lv=2):
    """Subdivides the head for real and presses the fine forms into it."""
    dg=bpy.context.evaluated_depsgraph_get(); me=bpy.data.meshes.new_from_object(o.evaluated_get(dg),preserve_all_data_layers=True,depsgraph=dg); o.modifiers.clear(); o.data=me; n=len(me.vertices); co=np.empty(n*3,np.float32); me.vertices.foreach_get('co',co); co=co.reshape(-1,3); nr=np.empty(n*3,np.float32); me.vertices.foreach_get('normal',nr); nr=nr.reshape(-1,3); C=np.empty((n,3),np.float32)
    for i,k in enumerate(('px','py','pz')): a=np.empty(n,np.float32); me.attributes[k].data.foreach_get('value',a); C[:,i]=a
    co+=nr*relief(C,b,smile,age,fold)[:,None]; me.vertices.foreach_set('co',co.ravel()); me.polygons.foreach_set('use_smooth',np.ones(len(me.polygons),bool)); me.update(); return o
