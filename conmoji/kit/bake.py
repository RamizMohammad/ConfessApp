"""Renders every avatar part as its own see-through picture.  blender -b --factory-startup -P bake.py -- renders 0 1 [name or prefix* …]
Each result is linear light (h, w, 3) + coverage, cut from the 720 sheet at `o`. pack.py turns them into the app's sprites."""
import sys,os,time,json; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__))); ARG=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else sys.argv[1:]
from studio import *
import wear as W2
OUT=ARG[0]; os.makedirs(OUT,exist_ok=True); Q=float(os.environ.get('Q','1')); PXS=int(os.environ.get('PXS','720')); TB=2                 # TB: the skin tone the pictures are stored in
def spp(n): return max(4,int(n*Q))
def store(name,c,a,box=None): o=(0,0) if box is None else (int(box[0]),int(box[1])); np.savez_compressed(f'{OUT}/{name}.npz',c=np.clip(c,0,60000).astype(np.float16),a=(np.clip(a,0,1)*65535).astype(np.uint16),o=np.array(o))
def flat(L): return [o for x in L if x is not None for o in (flat(x) if isinstance(x,(list,tuple)) else [x])]
def hide(*L):
    for o in flat(L): o.visible_camera=False
def show(*L):
    for o in flat(L): o.visible_camera=True; o.is_holdout=False
def hold(*L):
    for o in flat(L): o.is_holdout=True
def gone(*L):
    for o in flat(L): bpy.data.objects.remove(o)
GRAY=lambda v=.45:plain('gray',(v,v,v),.7,spec=.1)
def look(b=0,f=0,nose_=0,eyes=0,mouth=0,tone=TB,mat=None,sub=2,age=0.,freck=0.):
    """The skin of one person, fine forms and all."""
    V=body_of(b,f,nose_,eyes,mouth); m=mat or skin_mat(TONES[tone],lip=LIPS[b],oil=.8 if b==1 else 1.1,freck=freck); o=finish(head_obj(V,m,sub=sub),b,smile=SMILES.get(mouth,.1),age=age+EYEK[eyes].get('age',0)); return V,o
def lights(balls=None,hair=None,spark=False): light(eyes=balls,hair=hair,spark=spark); camera(PXS)
def cut(boxes): return boxes
def snap(b): return [int(b[0])//6*6,int(b[1])//6*6,-(-int(b[2])//6)*6,-(-int(b[3])//6)*6]
def pxbox(x0,z0,x1,z1): return snap([(x0/SPAN+.5)*720,(.5-(z1-CZ)/SPAN)*720,(x1/SPAN+.5)*720,(.5-(z0-CZ)/SPAN)*720])
def widest(mat=None): return [head_obj(body_of(b,f),mat or GRAY(),sub=1) for f,b in((1,2),(4,2),(6,2),(2,2),(0,0),(5,2),(3,2))]
def strands_of(d,mat): return [strands('hair',q,r,.35,mat,.55) for q,r in d]
def hairmat(rho,name='hair',rnd=.18,rough=.30):
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; nt.nodes.clear(); h=nt.nodes.new('ShaderNodeBsdfHairPrincipled'); o=nt.nodes.new('ShaderNodeOutputMaterial'); h.parametrization='COLOR'; h.inputs['Color'].default_value=(rho,rho,rho,1); h.inputs['Roughness'].default_value=rough; h.inputs['Radial Roughness'].default_value=.36; h.inputs['Random Roughness'].default_value=.12
    g=N(nt); inf=g.new('ShaderNodeHairInfo'); k=g.add(1.-rnd,g.mul(inf.outputs['Random'],rnd*2.)); cc=g.new('ShaderNodeCombineColor'); [g.lk(g.mul(k,rho),cc.inputs[i]) for i in range(3)]; g.lk(cc.outputs[0],h.inputs['Color']); nt.links.new(h.outputs[0],o.inputs[0]); m['h']=1; return m
RHO=(.022,.22,.72)
def three(setter,n,box=None):
    """The same picture with dark, middle and pale colouring: any colour can be mixed from these."""
    r=[]
    for v in RHO: setter(v); c,a=shoot(PXS,spp(n),box); r.append(c.mean(-1))
    return np.stack(r,-1),a
J={}
def job(name): 
    def d(f): J[name]=f; return f
    return d
# ── skin ──
for f_ in range(7):
    for b_ in range(3):
        def jb(f=f_,b=b_):
            reset(); V,o=look(b,f); balls=put_eyes(V,0,b,np.random.default_rng(5),0,lashmat(),Surf(V)); hide([x for x in bpy.data.objects if x.type=='CURVES']); lights(balls); c,a=shoot(PXS,spp(160)); store(f'head{f}_{b}',c,a)
        J[f'head{f_}_{b_}']=jb
for t_ in range(12):
    for b_ in(1,2):
        def jb(t=t_,b=b_): reset(); V,o=look(b,0,tone=t); lights([eyeball(*eye_axis(V0,q),eyeball_mat(IRIS[0])) for q in(-1,1)]); c,a=shoot(360 if PXS>=720 else PXS,spp(160)); np.savez_compressed(f'{OUT}/tr_skin{t}_{b}.npz',c=c.astype(np.float16),a=(a*65535).astype(np.uint16))
        J[f'tr_skin{t_}_{b_}']=jb
def jb(): reset(); V,o=look(0,0,tone=11); lights([eyeball(*eye_axis(V0,q),eyeball_mat(IRIS[0])) for q in(-1,1)]); c,a=shoot(PXS,spp(200)); np.savez_compressed(f'{OUT}/tr_shine.npz',c=c.astype(np.float16),a=(a*65535).astype(np.uint16))
J['tr_shine']=jb                                         # how deep skin catches the light
NB,MB,EB=pxbox(-3.6,-2.6,3.6,5.2),pxbox(-6.6,-8.4,6.6,.6),pxbox(-6.9,-.4,6.9,7.4)
def patch(name,box,**k):
    reset(); V,o=look(0,0,**k); balls=put_eyes(V,k.get('eyes',0),0,np.random.default_rng(5),0,lashmat(),Surf(V)); hide([x for x in bpy.data.objects if x.type in('CURVES',) or x.name.startswith(('liner','star'))]); lights(balls); c,a=shoot(PXS,spp(220),box); store(name,c,a,box)
J['base_nose']=lambda:patch('base_nose',NB); J['base_mouth']=lambda:patch('base_mouth',MB); J['base_eye']=lambda:patch('base_eye',EB)
for i in range(1,5): J[f'nose{i}']=lambda i=i:patch(f'nose{i}',NB,nose_=i)
for i in range(1,12): J[f'mouth{i}']=lambda i=i:patch(f'mouth{i}',MB,mouth=i)
for i in range(1,13): J[f'lid{i}']=lambda i=i:patch(f'lid{i}',EB,eyes=i)
J['freckles']=lambda:patch('freckles',pxbox(-7.2,-4.,7.2,8.),freck=1.7); J['base_freckles']=lambda:patch('base_freckles',pxbox(-7.2,-4.,7.2,8.))
for i in OPEN:
    def jb(i=i): reset(); V,o=look(0,0,mouth=i); hold(o); inside_mouth(V,i==5); lights(); c,a=shoot(PXS,spp(160),MB); store(f'in{i}',c,a,MB)
    J[f'in{i}']=jb
# ── eyes: once with a black iris, once with a grey one ──
def eyes_(name,k,b):
    for tag,col in(('n',(0,0,0)),('i',(.22,.22,.22))):
        reset(); V,o=look(b,0,eyes=k); hold(o); balls=put_eyes(V,k,b,np.random.default_rng(5),col,lashmat(),Surf(V)); hold([x for x in bpy.data.objects if x.name.startswith('star')]); lights(balls,spark=bool(EYEK[k].get('spark'))); c,a=shoot(PXS,spp(200),EB); store(f'{name}{tag}',c,a,EB)
for b_ in range(3): J[f'eye0_{b_}']=lambda b=b_:eyes_(f'eye0_{b}',0,b)
for k_ in range(1,13): J[f'eye{k_}']=lambda k=k_:eyes_(f'eye{k}',k,0)
def jb(): reset(); V,o=look(0,0,eyes=10); hold(o); put_eyes(V,10,0,np.random.default_rng(5),0,lashmat(),Surf(V)); hold([x for x in bpy.data.objects if not x.name.startswith('star') and x.type in('MESH','CURVES')]); lights(); c,a=shoot(PXS,spp(160),EB); store('star',c,a,EB)
J['star']=jb
# ── hair of every kind ──
def hairs(name,make,hold_,box=None,n=160,back=False):
    """make(material) grows it"""
    r=[]
    for v in RHO:
        reset(); hs=hold_(); hs=flat([hs]); hold(hs); m=hairmat(v); L=make(m); L=flat([L]); lights(hair=L); 
        if back: show(hs); hide(hs); bpy.context.scene.camera.data.clip_start=DIST-1.5
        c,a=shoot(PXS,spp(n),box); r.append(c.mean(-1))
    store(name,np.stack(r,-1),a,box)
def brows_(k,m): V=body_of(0); s=Surf(V); rng=np.random.default_rng(5); return [brow(V,s,q,m,rng,**browk(k,q,0)) for q in(-1,1)]
for k_ in range(7): J[f'brow{k_}']=lambda k=k_:hairs(f'brow{k}',lambda m:brows_(k,m),lambda:look(0)[1],pxbox(-7.,3.,7.,9.),200)
def beard_(k,m): V=V0+build(2); return strands_of(grow_beard(V,Field(V,'face0_2'),np.random.default_rng(5),k),m)
for k_ in range(1,8): J[f'beard{k_}']=lambda k=k_:hairs(f'beard{k}',lambda m:beard_(k,m),lambda:look(2)[1],pxbox(-9.,-14.,9.,5.),200)
FEMC=(5,6,7,9,10,11,13,14,15,16,18)
def grown(k): b=1 if k in FEMC else 2; return CUTS[k](V0+build(b),dressed(b),np.random.default_rng(3))
_g={}
def cut_(k,m):
    if k not in _g: _g.clear(); _g[k]=grown(k)
    d=_g[k]; return strands_of(d['front']+d.get('back',[]),m)
def torso(b=0): return W2.clothes(1,b,(.4,.4,.4))[0]
def behind_(k,m):
    if k not in _g: _g.clear(); _g[k]=grown(k)
    L=[]
    for q,r in _g[k]['front']+_g[k].get('back',[]): z=q[...,2]; w=((q[...,1]>-1.6)&(z<9.)).any(1); L.append((q[w],r[w]))
    return strands_of([x for x in L if len(x[0])],m)
for k_ in range(1,20):
    J[f'hair{k_}']=lambda k=k_:hairs(f'hair{k}',lambda m:cut_(k,m),lambda:[widest(),torso(1 if k in FEMC else 0)],None,200)
    if k_ in(5,6,7,9,10,13,14,15,16,18): J[f'back{k_}']=lambda k=k_:hairs(f'back{k}',lambda m:behind_(k,m),lambda:[head_obj(body_of(1),GRAY(),sub=1),torso(1)],None,120,True)
# colour training: what one shade of hair does to every pixel, for sixteen shades of grey
def jb():
    for k in(13,2,4):
        for i,v in enumerate(TR_RHO): reset(); hold(widest(),torso()); m=hairmat(v); L=cut_(k,m); lights(hair=L); c,a=shoot(300,spp(160)); np.savez_compressed(f'{OUT}/tr_hair{k}_{i}.npz',c=c.astype(np.float16),a=(a*65535).astype(np.uint16),v=v)
TR_RHO=(.008,.016,.022,.035,.06,.10,.16,.22,.32,.44,.58,.72,.86)
J['tr_hair']=jb
# ── shadows: how much light a thing takes from the face and shoulders under it ──
def shade(name,make,person=None,px=240,box=None):
    r=[]
    for with_ in(0,1):
        reset(); g=GRAY(.45); P=person(g) if person else [head_obj(body_of(0),g,sub=1),W2.clothes(1,0,(.45,.45,.45))[0]]
        if with_: hide(make())
        light(rim=0); camera(px); r.append(shoot(px,spp(260)))
    (c0,a0),(c1,a1)=r; k=c1[...,1]/np.maximum(c0[...,1],1e-4); np.savez_compressed(f'{OUT}/{name}.npz',k=np.clip(k,0,2).astype(np.float16),a=(a0*65535).astype(np.uint16))
for k_ in range(1,20): J[f'sh_hair{k_}']=lambda k=k_:shade(f'sh_hair{k}',lambda:cut_(k,hairmat(.10)))
def hatset(k,col=(.4,.4,.4)): return flat([W2.HATS[k](fabric_(k,col)) if k in(7,8,11) else W2.HATS[k]()])
def fabric_(k,col): return W2.fabric(col,{7:'jersey',8:'cotton',11:'fleece'}[k])
for k_ in range(1,12): J[f'sh_hat{k_}']=lambda k=k_:shade(f'sh_hat{k}',lambda:hatset(k))
for k_ in range(1,8): J[f'sh_glass{k_}']=lambda k=k_:shade(f'sh_glass{k}',lambda:put_glasses(k))
# ── clothes ──
def recolour(L,v):
    """New colour for the parts that take one (the pattern in the cloth stays)."""
    for o in flat([L]):
        for m in o.data.materials:
            for n in m.node_tree.nodes:
                if n.type=='COMBINE_COLOR':
                    for i in range(3): mu=n.inputs[i].links[0].from_node; mu.inputs[1].default_value=v
CB=(0,330,720,720)
for y_ in range(8):
    for b_ in range(3):
        def jb(y=y_,b=b_):
            reset(); V,o=look(b,0,sub=1,mat=GRAY()); a_,e_=W2.clothes(y,b,(.5,.5,.5)); trim(o,a_+e_); hold(o); hide(e_); lights(); c,a=three(lambda v:recolour(a_,v),130,CB); store(f'top{y}_{b}',c,a,CB)
            if e_: show(e_); hold(a_); c,a=shoot(PXS,spp(130),CB); store(f'extra{y}_{b}',c,a,CB)
            if y==7:                                         # white stripes on the same cloth
                show(a_); recolour(a_,.74); hold(o); t=o_stripes(a_[0]); c,a=shoot(PXS,spp(130),CB); store(f'extra7_{b}',c,a,CB)
            show(a_); show(e_); gone(o); recolour(a_,.22); reset_keep=None
            h=head_obj(body_of(b),GRAY(),sub=1); hide(h); bpy.context.scene.camera.data.clip_start=DIST-.5; c,a=three(lambda v:recolour(a_,v),60,CB); store(f'topb{y}_{b}',c,a,CB)
        J[f'top{y_}_{b_}']=jb
        J[f'sh_top{y_}_{b_}']=lambda y=y_,b=b_:shade(f'sh_top{y}_{b}',lambda:flat([W2.clothes(y,b)]),lambda g:[head_obj(body_of(b),g,sub=1)])
def o_stripes(o):
    """Only the stripes of a striped tee: everything between them is see-through."""
    m=o.data.materials[0]; nt=m.node_tree; g=N(nt); out=[n for n in nt.nodes if n.type=='OUTPUT_MATERIAL'][0]; b=nt.nodes['Principled BSDF']; tc=g.new('ShaderNodeTexCoord'); sp=g.new('ShaderNodeSeparateXYZ'); g.lk(tc.outputs['Object'],sp.inputs[0]); X,Y,Z_=sp.outputs; h=g.add(Z_,g.add(g.mul(g.mul(X,X),.010),g.mul(Y,-.10))); w=g.m('PINGPONG',g.add(h,.55),1.05); k=g.rng(w,.50,.56); mx=g.new('ShaderNodeMixShader'); t=g.new('ShaderNodeHoldout'); g.lk(k,mx.inputs[0]); g.lk(t.outputs[0],mx.inputs[1]); g.lk(b.outputs[0],mx.inputs[2]); g.lk(mx.outputs[0],out.inputs['Surface']); return m
# ── things with their own colours ──
for k_ in range(1,8):
    def jb(k=k_): reset(); hold(look(0,0,sub=1,mat=GRAY())[1]); put_glasses(k); lights(); B=pxbox(-9.6,-1.5,9.6,7.5); c,a=shoot(PXS,spp(260),B); store(f'glass{k}',c,a,B)
    J[f'glass{k_}']=jb
for k_ in range(1,6):
    def jb(k=k_): reset(); hold(look(0,0,sub=1,mat=GRAY())[1]); W2.earrings(k); lights(); B=pxbox(-10.6,-6.,10.6,7.5); c,a=shoot(PXS,spp(260),B); store(f'ear{k}',c,a,B)
    J[f'ear{k_}']=jb
for k_ in range(1,12):
    def jb(k=k_):
        reset(); H=widest() if k in(3,4,9,10) else [head_obj(body_of(b,f),GRAY(),sub=1) for f,b in(((0,1),(0,0),(1,1),(6,1),(4,1)) if k==7 else ((0,0),(0,1),(0,2)))]; T=torso(); hold(H,T if k!=7 else []); hide(T) if k==7 else None; L=hatset(k); lights(hair=[o for o in L if o.type=='CURVES'])
        if k in(7,8,11): c,a=three(lambda v:recolour(L,v),150)
        else: c,a=shoot(PXS,spp(220))
        store(f'hat{k}',c,a)
        if k in(7,11): gone(H,T); show(L); h=head_obj(body_of(1),GRAY(),sub=1); hide(h); bpy.context.scene.camera.data.clip_start=DIST-(-1. if k==7 else 0.); c,a=three(lambda v:recolour(L,v),80); store(f'hatback{k}',c,a)
    J[f'hat{k_}']=jb
if __name__=='__main__':
    w,n=int(ARG[1]),int(ARG[2]); pre=ARG[3:]; todo=[k for k in J if not pre or any(k==p or (p.endswith('*') and k.startswith(p[:-1])) for p in pre)]
    for k in todo[w::n]:
        if not pre and os.path.exists(f'{OUT}/{k}.done'): continue
        t=time.time()
        try: J[k](); open(f'{OUT}/{k}.done','w').close(); print(f'OK {k} {time.time()-t:.1f}s',flush=True)
        except Exception as e: import traceback; print('FAIL',k,repr(e),flush=True); traceback.print_exc()
    open(f'{OUT}/finished{w}','w').write('ok'); print('FINISHED',flush=True)
