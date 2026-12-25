"""Camera, light and picture for every portrait and every layer. The sheet shows 36 cm, centred 2 cm above the bridge of the nose."""
from builds import *; from hair import *; from faces import *; from beards import beard as grow_beard; from glasses import glasses as put_glasses; import wear
SPAN=36.; CZ=2.; DIST=190.
def light(rim=1.,eyes=None,hair=None,spark=False):
    s=bpy.context.scene; w=bpy.data.worlds.new('w'); s.world=w; w.use_nodes=True; w.node_tree.nodes['Background'].inputs[0].default_value=(.80,.86,.94,1); w.node_tree.nodes['Background'].inputs[1].default_value=.34
    area((-48,-92,60),(0,-5,1),46,60000,(1,.97,.935)); area((80,-80,8),(0,-5,0),80,21000,(.95,.97,1)); area((0,-70,-60),(0,0,-3),60,5200,(1,.95,.90))
    for loc,p in(((48,70,52),52000*rim),((-62,62,40),34000*rim)):                                  # light from behind: strong on hair, gentle on skin
        area(loc,(0,0,3),36,p*.22,(1,.985,.96))
        if hair: col=bpy.data.collections.get('strands') or bpy.data.collections.new('strands'); [col.objects.link(o) for o in hair if o.name not in col.objects]; area(loc,(0,0,3),36,p*.78,(1,.985,.96)).light_linking.receiver_collection=col
    if eyes:                                               # a window and a fill that only the eyes reflect
        col=bpy.data.collections.new('eyes'); [col.objects.link(o) for o in eyes]
        for loc,sz,p in(((-34,-88,52),17,9500),((40,-80,-22),30,3000))+((((30,-92,40),9,4200),((-22,-90,-24),9,3000)) if spark else ()):
            o=area(loc,(0,-9,3.5),sz,p); o.visible_diffuse=False; o.light_linking.receiver_collection=col
def camera(res=720): return cam((0,-DIST,CZ),(0,0,CZ),36*(DIST-6)/SPAN,res)
def shoot(res=720,spp=40,box=None,alpha=True):
    """Linear light, premultiplied removed: (h,w,3), (h,w). box in sheet pixels of 720."""
    s=bpy.context.scene; r=s.render; r.resolution_x=r.resolution_y=res; r.film_transparent=alpha; s.view_settings.view_transform='Raw'; s.view_settings.look='None'; r.image_settings.file_format='OPEN_EXR'; r.image_settings.color_mode='RGBA'; r.image_settings.color_depth='32'; s.cycles.samples=spp; s.cycles.use_denoising=True; s.cycles.denoiser='OPENIMAGEDENOISE'; s.cycles.max_bounces=7; s.cycles.transparent_max_bounces=8; s.cycles_curves.shape='RIBBONS'
    if box: a,b,c,d=[v/720. for v in box]; r.use_border=r.use_crop_to_border=True; r.border_min_x,r.border_max_x,r.border_min_y,r.border_max_y=a,c,1-d,1-b
    else: r.use_border=False
    p=f'/tmp/sh{os.getpid()}.exr'; r.filepath=p; t=time.time(); bpy.ops.render.render(write_still=True); im=bpy.data.images.load(p); im.colorspace_settings.name='Non-Color'; w,h=im.size; f=np.empty(w*h*4,np.float32); im.pixels.foreach_get(f); bpy.data.images.remove(im); f=f.reshape(h,w,4)[::-1].copy(); al=np.clip(f[...,3],0,1); c=f[...,:3]/np.maximum(al,1e-4)[...,None]; c[al<.003]=0; shoot.t=time.time()-t; return c,al
from cloth import tee,cloth_mat
EXPO=1.55
def soft(x,a=.42): return np.where(x<a,x,a+(1-a)*(1-np.exp(-(np.maximum(x,a)-a)/(1-a))))
def grade(c,ex=1.0):
    """Light → screen: true colour in the middle tones, highlights that roll off instead of clipping, a little contrast."""
    x=np.clip(np.asarray(c,np.float32)*EXPO*ex,0,None); Y=(x*np.float32([.2126,.7152,.0722])).sum(-1,keepdims=True); y=.62*soft(x)+.38*np.clip(x*soft(Y)/np.maximum(Y,1e-5),0,1.05); y=np.clip(y,0,1); y=np.where(y<=.0031308,y*12.92,1.055*np.maximum(y,1e-6)**(1/2.4)-.055); return np.clip(y-.032*np.sin(2*np.pi*y),0,1)
def save(p,c,al,bg=(.80,.81,.82),ex=1.0):
    import cv2; g=grade(c,ex)*al[...,None]+np.array(bg)*(1-al[...,None]); cv2.imwrite(p,(g[...,::-1]*255+.5).astype(np.uint8)); return g
def trim(o,cloth,poke=1.3):
    """Takes away the skin that cloth covers, so it never shows through; an open collar keeps its skin."""
    import bmesh
    V=[];F=[];n=0
    for c in cloth:
        me=c.data; v=np.empty(len(me.vertices)*3,np.float32); me.vertices.foreach_get('co',v); V+=[tuple(p) for p in v.reshape(-1,3)]; F+=[tuple(i+n for i in p.vertices) for p in me.polygons]; n=len(V)
    t=BVHTree.FromPolygons(V,F); bm=bmesh.new(); bm.from_mesh(o.data); bm.verts.ensure_lookup_table(); kill=[]
    for v in bm.verts:
        x,y,z=v.co
        if z<-8.:
            for dx,dz in((0,0),(0,.8),(.7,.2),(-.7,.2),(0,-.7)):                                 # well inside the cloth, not just at its edge
                h=t.ray_cast(Vector((x+dx,-40.,z+dz)),Vector((0,1.,0)))
                if h[0] is None or h[0].y>y+poke: break
            else: kill.append(v)
    bmesh.ops.delete(bm,geom=kill,context='VERTS'); bm.to_mesh(o.data); bm.free()
TONES=[lin(h) for h in('#FFE0C7','#F6CBA5','#E8B184','#D39A68','#B57A4E','#94603B','#6F452A','#4E301E','#FFEBDD','#C68B5E','#E2A77F','#3A2216')]
if os.path.exists(HERE+'/cache/tones.npy'): TONES=list(np.load(HERE+'/cache/tones.npy'))
LASH=None
def lashmat():
    m=bpy.data.materials.new('lash'); m.use_nodes=True; b=m.node_tree.nodes['Principled BSDF']; b.inputs['Base Color'].default_value=(.007,.005,.0045,1); b.inputs['Roughness'].default_value=.38; return m
IRIS={0:(.062,.028,.013),1:(.135,.058,.022),2:(.16,.105,.035),3:(.085,.13,.055),4:(.075,.15,.24),5:(.15,.175,.19)}
def body_of(b=0,face_=0,nose_=0,eyes=0,mouth=0):
    """The skin for a set of parts (mean head + build + face + nose + expression)."""
    return V0+build(b)+face(face_)+nose(nose_)+pose(MOUTHS[mouth],'mouth')+pose(EYES[eyes],'eye')
def put_eyes(V,k,b,rng,iris,lm,surf,balls=True):
    """Eyeballs, lashes and what is painted round them."""
    e=EYEK[k]; out=[]; em=eyeball_mat(IRIS[iris] if isinstance(iris,int) else iris,R=.60*e.get('iris',1.),pupil=.21*e.get('iris',1.)**1.5,tired=1. if k==11 else 0.); L_={0:(.95,.95,1.),1:(1.18,1.1,1.3),2:(.72,.65,.8)}[b]
    for q in(-1,1):
        c,r=eye_axis(V0,q); s=np.clip(blinkof(k,q),0,1); out.append(eyeball(c,r,em,look=e.get('gaze',(0,0)))); lashes(V,q,lm,rng,look=L_[0]*e.get('look',1.),up=L_[1]*e.get('up',1.),dens=L_[2]*e.get('dens',1.),shut=s)
        if e.get('liner'): liner(V,surf,q,plain('ink',(.006,.005,.006),.35,spec=.3))
    if e.get('stars'): stars(V,surf,plain('gold',(.95,.62,.16),.22,metal=1.))
    return out
def person_scene(b=0,tone=3,hair=6,mel=.93,red=.2,iris=0,seed=5,beard=0.,face_=0,nose_=0,eyes=0,mouth=0,brows=0,res=720,clothes=1,stripes=0,freck=0.,age=0.,rnd=.2,facial=0,glass=0,hat=0,ear=0,cloth=(.035,.036,.042),scarf=(.10,.12,.20),sub=2,mode='person'):
    s=reset(); rng=np.random.default_rng(seed); V=body_of(b,face_,nose_,eyes,mouth); surf=Surf(V); sk=skin_mat(TONES[tone] if isinstance(tone,int) else lin(tone),freck=freck,lip=LIPS[b],oil=.8 if b==1 else 1.1); o=finish(head_obj(V,sk,beard=beard,sub=sub),b,smile=SMILES.get(mouth,.1),age=age+EYEK[eyes].get('age',0)); lm=lashmat(); hm=hair_mat(mel,red,rnd=rnd); balls=put_eyes(V,eyes,b,rng,iris,lm,surf)
    if mouth in OPEN: inside_mouth(V,mouth==5)
    for q in(-1,1): brow(V,surf,q,hm,rng,**browk(brows,q,b))
    F=dressed(b)
    if hair:
        d=CUTS[hair](V,F,rng)
        for q,r in d['front']+d.get('back',[]): strands('hair',q,r,.35,hm,.55)
    if facial:
        Fv=Field(V0+build(b)+face(face_),f'face{face_}_{b}')
        for q,r in grow_beard(V,Fv,rng,facial): strands('beard',q,r,.3,hm,.5)
    if glass: put_glasses(glass)
    if hat: wear.HATS[hat](cloth_mat(cloth if hat==11 else scarf)) if hat in(7,8,11) else wear.HATS[hat]()
    if ear: wear.earrings(ear)
    if clothes is not None: a_,e_=wear.clothes(clothes,b,cloth); trim(o,a_+e_)
    light(eyes=balls,hair=[o for o in bpy.data.objects if o.type=='CURVES']); camera(res); return dict(V=V,F=F,surf=surf,rng=rng,skin=o)
LIPS={0:(.24,.36),1:(.28,.62),2:(.22,.22)}
