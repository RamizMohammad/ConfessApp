"""A person built on the ICT-FaceKit scan model (MIT): skin, eyes, lashes, brows. Units are centimetres."""
from model import *
from lite import *
LM=[1225,1888,1052,367,1719,1722,2199,1447,966,3661,4390,3927,3924,2608,3272,4088,3443,268,493,1914,2044,1401,3615,4240,4114,2734,2509,978,4527,4942,4857,1140,2075,1147,4269,3360,1507,1542,1537,1528,1518,1511,3742,3751,3756,3721,3725,3732,5708,5695,2081,0,4275,6200,6213,6346,6461,5518,5957,5841,5702,5711,5533,6216,6207,6470,5517,5966]
NS=11248                                                   # verts of face + back of the head
def ss(a,b,x): t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)
def gau(P,c,r):
    d=(P-np.asarray(c,float))/np.asarray(r,float); return np.exp(-(d*d).sum(-1))
def both(P,c,r): c=np.asarray(c,float); return np.maximum(gau(P,c,r),gau(P,c*[-1,1,1],r))
def closed(pts,n=400):
    return loop(np.asarray(pts,float),n)
def sdf(P2,lp):                                          # + inside, − outside
    d,_=cKDTree(lp).query(P2); return np.where(inside(P2,lp),d,-d)
# ── melanin / blood colour model: log-reflectance falls with each pigment ──
BASE=np.array([.93,.80,.70]); MEL=np.array([.36,.72,1.12]); HEM=np.array([.10,.62,.50])
def tone(m,h): return BASE*np.exp(-(m*MEL+h*HEM))
def lin(hexs): 
    c=np.array([int(hexs.lstrip('#')[i:i+2],16)/255 for i in(0,2,4)]); return np.where(c<=.04045,c/12.92,((c+.055)/1.055)**2.4)
def fit_tone(rgb):
    A=np.stack([MEL,HEM],1); y=np.log(BASE/np.maximum(rgb,1e-3)); x=np.linalg.lstsq(A,y,rcond=None)[0]
    if x[1]<0: x=np.array([(A[:,0]@y)/(A[:,0]@A[:,0]),0.])
    return np.maximum(x,0)
# ── zones painted on the mean head, carried to every other head by the vertices ──
def zones(beard=0.):
    P=V0[:NS]; n=len(P); x,y,z=P.T; ax=np.abs(x)
    lip=closed(V0[[LM[i] for i in range(48,60)]][:,:2]); s=sdf(P[:,:2],lip); s=np.where((z>8.6)&(y<-2)&(y>-5),s,-3.); q=(ax>1.9)&(z<9.9); s[q]=np.minimum(s[q],.3)
    h=np.zeros(n); m=np.zeros(n)
    h+=.30*both(P,(4.3,-.5,8.3),(2.0,1.7,2.6))              # cheeks
    h+=.32*gau(P,(0,.45,12.6),(1.2,.9,1.6))                 # tip of the nose
    h+=.30*both(P,(1.45,-.35,10.9),(.75,.75,1.0))           # its wings
    h+=.18*gau(P,(0,-6.1,10.6),(1.5,1.1,2))                 # chin
    h+=.16*ss(7.25,8.3,ax)*((y>-3.2)&(y<6.2)&(z<4.2))       # ears
    h+=.24*both(P,(3.2,4.25,9.3),(1.6,.50,1.6))             # upper lids
    h+=.14*both(P,(3.0,2.35,9.0),(1.5,.55,1.4))             # under the eyes
    h+=.26*both(P,(1.75,3.25,9.2),(.5,.6,.8))
    h-=.04*gau(P,(0,8.5,9),(5,2.4,5)); h-=.10*ss(-8,-10,y)
    m+=.10*both(P,(3.1,2.15,9.0),(1.6,.65,1.6)); m+=.10*both(P,(3.2,4.4,9.2),(1.7,.6,1.6)); m-=.05*both(P,(4.3,-.6,8.3),(2.2,1.8,2.6)); m+=.05*gau(P,(0,8.5,9),(6,3,6)); m+=.08*ss(-8,-11,y); m+=.05*both(P,(2.9,-3.3,10.2),(.7,.7,1.2))
    nst=np.maximum(gau(P,(.62,-.75,10.9),(.44,.42,.75)),gau(P,(-.62,-.75,10.9),(.44,.42,.75)))*ss(11.45,11.0,z)*(y<-.40)*ss(-1.0,-.84,y); nst=np.clip(1.3*nst,0,.93); sock=np.maximum(gau(P,(3.1,3.6,8.2),(1.3,.6,.55)),gau(P,(-3.1,3.6,8.2),(1.3,.6,.55)))*(z<8.75)
    jaw=ss(-1.2,-3.4,y)*ss(-10.5,-8.3,y)*ss(.5,3.2,z)*(1-gau(P,(0,-1.2,11.5),(1.6,.9,2))); b=jaw*(1-ss(-.15,.12,s))*(1-.75*both(P,(4.4,-1.2,8.4),(2.2,1.6,3)))   # where a beard would be
    fr=np.clip(1.15*both(P,(3.6,.4,9.),(2.6,1.7,3.))+1.0*gau(P,(0,1.2,12.),(1.7,1.6,2.5))+.35*gau(P,(0,7.6,10.),(4.5,2.2,4.)),0,1)*(1-ss(-.4,.1,s))*ss(0.,.6,np.hypot((ax-3.1)/1.9,(y-3.4)/1.)-.75)
    return dict(lip=s,hb=h,ml=m,bd=b*beard,nst=nst,fr=fr,px=x,py=y,pz=z)
def attr(o,name,v):
    a=o.data.attributes.new(name,'FLOAT','POINT'); a.data.foreach_set('value',np.asarray(v,np.float32))
class N:                                                   # tiny helper to write shader maths as Python
    def __init__(s,nt): s.nt=nt
    def new(s,t,**k):
        n=s.nt.nodes.new(t)
        for a,b in k.items(): setattr(n,a,b)
        return n
    def lk(s,a,b): s.nt.links.new(a,b)
    def set(s,sock,v):
        if hasattr(v,'is_output') or hasattr(v,'links'): s.lk(v,sock)
        else: sock.default_value=v
    def m(s,op,a,b=0.,c=0.,clamp=False):
        n=s.new('ShaderNodeMath',operation=op,use_clamp=clamp); s.set(n.inputs[0],a); s.set(n.inputs[1],b); s.set(n.inputs[2],c); return n.outputs[0]
    def add(s,a,b): return s.m('ADD',a,b)
    def mul(s,a,b): return s.m('MULTIPLY',a,b)
    def sub(s,a,b): return s.m('SUBTRACT',a,b)
    def at(s,name): return s.new('ShaderNodeAttribute',attribute_name=name).outputs['Fac']
    def rng(s,v,a,b,c=0.,d=1.,smooth=True):
        n=s.new('ShaderNodeMapRange',interpolation_type='SMOOTHSTEP' if smooth else 'LINEAR'); s.set(n.inputs['Value'],v); n.inputs['From Min'].default_value=a; n.inputs['From Max'].default_value=b; n.inputs['To Min'].default_value=c; n.inputs['To Max'].default_value=d; return n.outputs[0]
    def noise(s,vec,scale,detail=3,rough=.55,dist=0.):
        n=s.new('ShaderNodeTexNoise'); s.lk(vec,n.inputs['Vector']); n.inputs['Scale'].default_value=scale; n.inputs['Detail'].default_value=detail; n.inputs['Roughness'].default_value=rough; n.inputs['Distortion'].default_value=dist; return n.outputs['Fac'] if 'Fac' in n.outputs else n.outputs[0]
    def voro(s,vec,scale,feature='F1'):
        n=s.new('ShaderNodeTexVoronoi',feature=feature); s.lk(vec,n.inputs['Vector']); n.inputs['Scale'].default_value=scale; return n.outputs['Distance']
    def xyz(s,a,b,c):
        n=s.new('ShaderNodeCombineXYZ'); s.set(n.inputs[0],a); s.set(n.inputs[1],b); s.set(n.inputs[2],c); return n.outputs[0]
    def stain(s,base,m,h,dark=None,rose=None):
        """base colour with extra melanin m and blood h (negative = less), then shade `dark` 0…1"""
        r=[]
        for i in range(3):
            q=s.add(s.mul(m,float(MEL[i])),s.mul(h,float(HEM[i]))); q=s.add(q,s.mul(rose,(.0,.15,-.07)[i])) if rose is not None else q; v=s.mul(s.m('EXPONENT',s.mul(q,-1.)),float(base[i])); r.append(s.mul(v,dark) if dark is not None else v)
        n=s.new('ShaderNodeCombineColor'); [s.lk(s.m('MINIMUM',a,.93),n.inputs[i]) for i,a in enumerate(r)]; return n.outputs[0]
def skin_mat(base,name='skin',freck=0.,lip=(.30,.62),oil=1.,sss=1.,rough=0.):
    """base: linear colour of plain, evenly lit skin. Everything else is more or less melanin and blood than that."""
    base=np.asarray(base,float); Y=float(base@[.2126,.7152,.0722]); lt=float(ss(.02,.42,Y)); kh=.40+.60*lt; km=1.15-.35*lt
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; g=N(nt); b=nt.nodes['Principled BSDF']; P=g.xyz(g.at('px'),g.at('py'),g.at('pz'))
    big=g.sub(g.noise(P,.45,3),.5); mid=g.sub(g.noise(P,1.7,4,.6),.5); fine=g.sub(g.noise(P,7.,4,.65),.5); vf=g.sub(g.noise(P,22.,2,.6),.5)
    L=g.at('lip'); edge=g.add(L,g.mul(mid,.10)); lipm=g.rng(edge,-.10,.14); bd=g.at('bd')
    H=g.add(g.sub(g.at('hb'),.04),g.add(g.mul(mid,.26),g.add(g.mul(big,.18),g.mul(fine,.26)))); H=g.mul(H,kh)
    M=g.add(g.at('ml'),g.add(g.mul(mid,.17),g.add(g.mul(fine,.20),g.mul(vf,.16)))); M=g.mul(M,km)
    if freck:                                               # small round spots of different sizes, thickest over the nose and cheeks
        spots=[]
        for sc,sz in((3.1,.21),(4.6,.24),(2.2,.13)):
            v=g.new('ShaderNodeTexVoronoi'); g.lk(P,v.inputs['Vector']); v.inputs['Scale'].default_value=sc; sp=g.new('ShaderNodeSeparateColor'); g.lk(v.outputs['Color'],sp.inputs[0]); r_=g.mul(sp.outputs[0],sz); on=g.m('GREATER_THAN',sp.outputs[1],.45); d_=g.sub(v.outputs['Distance'],r_); spots.append(g.mul(g.mul(g.rng(d_,.045,-.05),on),g.add(.45,g.mul(sp.outputs[2],.55))))
        f=g.m('MAXIMUM',spots[0],g.m('MAXIMUM',spots[1],spots[2])); M=g.add(M,g.mul(g.mul(f,g.at('fr')),freck))
    M=g.add(M,g.mul(bd,g.add(.34,g.mul(vf,.6)))); H=g.sub(H,g.mul(bd,.16))
    ls=g.noise(g.xyz(g.mul(g.at('px'),5.5),g.mul(g.at('py'),.7),0.),1.,3,.6)                  # the fine upright lines of a lip
    lH=g.add(lip[1]*(.45+.55*lt),g.mul(g.sub(ls,.5),.50)); inn=g.rng(L,.05,.75,0.,.26); lM=g.add(lip[0]*(1.25-.35*lt),g.mul(mid,.2))
    M=g.add(g.mul(M,g.sub(1.,lipm)),g.mul(lM,lipm)); H=g.add(g.mul(H,g.sub(1.,lipm)),g.mul(g.add(lH,inn),lipm))
    g.lk(g.stain(base,M,H,g.sub(1.,g.at('nst')),lipm),b.inputs['Base Color'])
    b.subsurface_method='RANDOM_WALK'; b.inputs['Subsurface Weight'].default_value=sss; b.inputs['Subsurface Radius'].default_value=(.36,.145,.080); b.inputs['Subsurface Scale'].default_value=.42
    T=g.at('oil'); r=g.sub(.55+rough,g.mul(T,.15*oil)); r=g.add(r,g.mul(fine,.26)); r=g.add(g.mul(r,g.sub(1.,lipm)),g.mul(g.add(.36,g.mul(ls,.12)),lipm)); g.lk(g.m('MAXIMUM',r,.18),b.inputs['Roughness'])
    b.inputs['Specular IOR Level'].default_value=.45; b.inputs['IOR'].default_value=1.42
    por=g.voro(P,13.); hgt=g.add(g.mul(g.rng(por,.0,.45),.55),g.mul(g.noise(P,9.,5,.7),.9)); hgt=g.add(g.mul(hgt,g.sub(1.,lipm)),g.mul(g.mul(ls,1.9),lipm))
    bp=g.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=.6; bp.inputs['Distance'].default_value=.022; g.lk(hgt,bp.inputs['Height']); g.lk(bp.outputs[0],b.inputs['Normal'])
    b.inputs['Sheen Weight'].default_value=.05; b.inputs['Sheen Roughness'].default_value=.4; b.inputs['Sheen Tint'].default_value=(*np.clip(base**.5,0,1),1)
    return m
def oil_map():
    P=V0[:NS]; return np.clip(.9*gau(P,(0,7.5,10.5),(3.2,2.0,3))+1.0*gau(P,(0,1.4,12.2),(.9,1.9,1.6))+.5*gau(P,(0,-6.2,10.6),(1.2,.9,2))+.6*both(P,(4.3,1.0,8.8),(1.4,.9,2)),0,1)
def head_obj(V,mat,beard=0.,sub=2,paint=None):
    """Face, back of the head, inside of the mouth and eye sockets as one mesh with its zones as attributes."""
    o,used=mesh('head',V,['M_Face','M_BackHead'],[mat],True,sub); z=zones(beard); z['oil']=oil_map()
    if paint: z.update(paint)
    n=len(V0)-NS; sock=np.arange(NS,len(V0)); mo=sock<13294; ins=dict(lip=np.where(mo,1.2,-3.),hb=np.where(mo,.15,.55),ml=np.where(mo,.25,.1),nst=np.where(mo,np.clip(.25+.35*(10.6-V0[NS:,2]),0,.88),.35),px=V0[NS:,0],py=V0[NS:,1],pz=V0[NS:,2])
    for k,v in z.items(): attr(o,k,np.concatenate([v,ins.get(k,np.zeros(n))])[used])
    return o
def plain(name,col,rough=.4,sss=0.,rad=(.3,.12,.08),coat=0.,metal=0.,spec=.5,bump_=None):
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; b=nt.nodes['Principled BSDF']; b.inputs['Base Color'].default_value=(*col,1); b.inputs['Roughness'].default_value=rough; b.inputs['Subsurface Weight'].default_value=sss; b.inputs['Subsurface Radius'].default_value=rad; b.inputs['Subsurface Scale'].default_value=1.; b.inputs['Coat Weight'].default_value=coat; b.inputs['Coat Roughness'].default_value=.06; b.inputs['Metallic'].default_value=metal; b.inputs['Specular IOR Level'].default_value=spec
    if bump_: g=N(nt); tc=g.new('ShaderNodeTexCoord'); bp=g.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=bump_[1]; bp.inputs['Distance'].default_value=.05; g.lk(g.noise(tc.outputs['Object'],bump_[0],3,.6),bp.inputs['Height']); g.lk(bp.outputs[0],b.inputs['Normal'])
    return m
def solid(name,V,F,mat,smooth=True,sub=0):
    me=bpy.data.meshes.new(name); me.from_pydata([tuple(map(float,v)) for v in V],[],[tuple(int(i) for i in f) for f in F]); me.polygons.foreach_set('use_smooth',np.full(len(me.polygons),smooth)); me.materials.append(mat); me.update(); o=bpy.data.objects.new(name,me); bpy.context.scene.collection.objects.link(o)
    if sub: d=o.modifiers.new('s','SUBSURF'); d.levels=d.render_levels=sub
    return o
def inside_mouth(V,out=False):
    r=[mesh('gums',V,['M_GumsTongue'],[plain('gum',(.46,.13,.12),.32,.6,coat=.5)],True,1)[0],mesh('teeth',V,['M_Teeth'],[plain('tooth',(.66,.585,.475),.24,.35,(.12,.10,.08),coat=.5)],True,1)[0]]
    if out:
        y0=(V[LM[62]][1]+V[LM[66]][1])/2-.12; z0=V[LM[57]][2]; c=curve([(0,y0+.25,z0-3.6),(0,y0+.10,z0-1.6),(0,y0+.02,z0-.25),(0,y0-.42,z0+.62),(0,y0-1.25,z0+.72),(0,y0-2.05,z0+.42)],44); T=np.gradient(c,axis=0); T/=np.linalg.norm(T,axis=1)[:,None]; Nn=np.cross(np.array([1.,0,0]),T); s=np.linspace(0,1,44); hw=1.12*np.interp(s,[0,.5,.8,1],[1,1.02,.92,.60]); hw[-7:]*=np.sqrt(np.clip(1-((s[-7:]-s[-7])/(1-s[-7]))**2,.02,1)); a=np.linspace(0,2*np.pi,28,endpoint=False); Q=[]
        for i in range(44):
            u=np.cos(a); v=np.sin(a); th=.34*np.where(v>0,1,.75)*(hw[i]/1.12)**.5; gr=-.13*np.exp(-(u/.16)**2)*(v>0)*np.interp(s[i],[.3,.9,1],[1,.8,0]); Q.append(c[i]+np.stack([u*hw[i],0*u,0*u],1)-Nn[i]*(-(np.abs(v)**.8*np.sign(v)*th+gr))[:,None])
        W=world(np.concatenate(Q)); F=[(i*28+j,(i+1)*28+j,(i+1)*28+(j+1)%28,i*28+(j+1)%28) for i in range(43) for j in range(28)]+[tuple(range(43*28,44*28))]; r.append(solid('tongue',W,F,plain('tongue',(.62,.215,.205),.34,.7,(.35,.14,.10),coat=.45,bump_=(11.,.35)),sub=1))
    return r
# ── eyes ──
def eye_axis(V,s):                                         # s=+1 the head's left (x>0)
    a,b=(21451,22221) if s>0 else (23021,23791); S=V[a:b]; c=(S.min(0)+S.max(0))/2; r=(S[:,0].max()-S[:,0].min())/2; return np.array([c[0],c[1],S[:,2].min()+r]),r
def eyeball_mat(iris,pupil=.21,R=.60,name='eye',tired=0.):
    """Everything is painted by the angle from the way the eye looks: white with veins, limbus ring, iris fibres, pupil."""
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; g=N(nt); b=nt.nodes['Principled BSDF']; tc=g.new('ShaderNodeTexCoord'); sp=g.new('ShaderNodeSeparateXYZ'); g.lk(tc.outputs['Object'],sp.inputs[0]); X,Y,Zz=sp.outputs
    rr=g.m('SQRT',g.add(g.mul(X,X),g.mul(Zz,Zz))); an=g.m('ARCTAN2',Zz,X); r=g.m('DIVIDE',rr,R)
    cs,sn=g.m('COSINE',an),g.m('SINE',an)
    f1=g.noise(g.xyz(g.mul(cs,5.5),g.mul(sn,5.5),g.mul(r,.9)),1.,5,.66,.5); f2=g.noise(g.xyz(g.mul(cs,17.),g.mul(sn,17.),g.mul(r,1.6)),1.,3,.6); fib=g.add(g.mul(g.sub(f1,.5),1.5),g.mul(g.sub(f2,.5),1.0))
    coll=g.rng(g.add(r,g.mul(fib,.10)),.50,.64)             # the paler ring round the pupil
    c0=np.asarray(iris,float)
    def col(c): n=g.new('ShaderNodeCombineColor'); [setattr(n.inputs[i],'default_value',float(c[i])) for i in range(3)]; return n.outputs[0]
    def mix(f,a,b_,t='MIX'):
        n=g.new('ShaderNodeMix',data_type='RGBA',blend_type=t); g.set(n.inputs[0],f); g.lk(a,n.inputs[6]); g.lk(b_,n.inputs[7]); return n.outputs[2]
    warm=c0*np.array([1.5,1.18,.85])+.012; ir=mix(coll,col(np.clip(warm*1.25,0,1)),col(c0))
    v=g.add(1.,g.mul(fib,.85)); v=g.m('MAXIMUM',v,.25); lit=g.rng(Zz,.45*R,-.75*R,.62,1.75); lim=g.rng(r,.74,1.0,1.,.26); v=g.mul(g.mul(v,lit),lim)
    vv=g.new('ShaderNodeCombineColor'); [g.lk(v,vv.inputs[i]) for i in range(3)]; ir=mix(1.,ir,vv.outputs[0],'MULTIPLY')
    pu=g.rng(g.add(rr,g.mul(g.sub(f2,.5),.02)),pupil-.018,pupil+.022); ir=mix(pu,col((.0015,.0014,.0014)),ir)
    ve=g.voro(g.xyz(g.mul(X,1.0),g.mul(Y,1.0),g.mul(Zz,2.2)),3.2,'DISTANCE_TO_EDGE'); vein=g.mul(g.rng(ve,.035,.0),g.rng(rr,.95,1.45)); wh=mix(g.rng(rr,.75,1.45,0.,.75+.2*tired),col((.70,.655,.62)),col((.60,.42,.36))); wh=mix(g.mul(vein,.20+.35*tired),wh,col((.55,.16,.12)))
    li=g.rng(r,.94,1.09); fin=mix(li,ir,wh); g.lk(fin,b.inputs['Base Color'])
    b.inputs['Roughness'].default_value=.35; b.inputs['Specular IOR Level'].default_value=.0; b.inputs['Coat Weight'].default_value=.85; b.inputs['Coat Roughness'].default_value=.02; b.inputs['Coat IOR'].default_value=1.376
    b.inputs['Subsurface Weight'].default_value=.0
    return m
def eyeball(c,r,mat,look=(0,0),bulge=.13,name='ball'):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=96,ring_count=96,radius=1.); o=bpy.context.object; o.name=name; n=len(o.data.vertices); q=np.empty(n*3,np.float32); o.data.vertices.foreach_get('co',q); q=q.reshape(-1,3); q=np.stack([q[:,0],-q[:,2],q[:,1]],1)          # pole to the front (−y)
    a=np.hypot(q[:,0],q[:,2]); k=np.where(q[:,1]<0,np.exp(-(a/.40)**4),0); q=q*(r+bulge*k)[:,None]; o.data.vertices.foreach_set('co',q.ravel()); o.data.polygons.foreach_set('use_smooth',np.ones(len(o.data.polygons),bool)); o.data.update(); o.data.materials.append(mat); W=world(c[None])[0]; o.location=W; o.rotation_euler=(math.radians(-look[1]),0,math.radians(look[0])); return o
# ── strands ──
def strands(name,paths,r0,r1,mat,tip=.35):
    """paths: (n,k,3) in world space; r0 root radius, tapering after `tip`"""
    n,k,_=paths.shape; cu=bpy.data.hair_curves.new(name); cu.add_curves([k]*n); cu.attributes['position'].data.foreach_set('vector',paths.astype(np.float32).ravel()) if 'position' in cu.attributes else None
    t=np.linspace(0,1,k); w=np.asarray(r0,float).reshape(-1,1)*np.ones((n,1))*(1-ss(tip,1.,t)*(1-r1)); a=cu.attributes.get('radius') or cu.attributes.new('radius','FLOAT','POINT'); a.data.foreach_set('value',w.astype(np.float32).ravel())
    o=bpy.data.objects.new(name,cu); cu.materials.append(mat); bpy.context.scene.collection.objects.link(o); return o
def hair_mat(mel,red=0.,rough=.32,rad=.34,name='hair',rnd=.25,coat=0.,tint=None):
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; nt.nodes.clear(); h=nt.nodes.new('ShaderNodeBsdfHairPrincipled'); o=nt.nodes.new('ShaderNodeOutputMaterial'); h.parametrization='MELANIN'; h.inputs['Melanin'].default_value=mel; h.inputs['Melanin Redness'].default_value=red; h.inputs['Roughness'].default_value=rough; h.inputs['Radial Roughness'].default_value=rad; h.inputs['Random Color'].default_value=rnd; h.inputs['Random Roughness'].default_value=.15
    if tint is not None: h.inputs['Tint'].default_value=(*tint,1)
    nt.links.new(h.outputs[0],o.inputs[0]); return m
