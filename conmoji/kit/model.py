import bpy, numpy as np, math, sys, time, os
HERE=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,HERE)
Z=np.load(HERE+'/human.npz'); V0=Z['V0'].astype(np.float64); VT=Z['VT']; FI=Z['FI']; FTI=Z['FTI']; L=Z['L'].astype(np.int64); M=Z['M'].astype(np.int64); MATS=[str(m) for m in Z['mats']]; EXN=[str(x) for x in Z['exn']]; EX=Z['ex'].astype(np.float32)
class _ID:                                                 # the hundred ways real faces differ; only needed to shape new builds (prepare step)
    a=None
    def __getitem__(s,k):
        if _ID.a is None: _ID.a=np.load(HERE+'/ict.npz')['ident']
        return _ID.a[k]
ID=_ID()
ST=np.concatenate([[0],np.cumsum(L)[:-1]])
def shape(ident=None,ex=None):
    V=V0.copy()
    if ident is not None:
        for i,c in (ident.items() if isinstance(ident,dict) else enumerate(ident)): V+=c*ID[i]
    for k,w in (ex or {}).items():
        for n in ([k] if k in EXN else [k+'_L',k+'_R']): V+=w*EX[EXN.index(n)]
    return V
def world(V): return np.stack([V[:,0],-V[:,2],V[:,1]],1)       # y up → z up, face looks to −y
def gpu():
    """Turns the Mac's GPU on if there is one."""
    if sys.platform!='darwin': return False
    p=bpy.context.preferences.addons['cycles'].preferences; p.compute_device_type='METAL'; ok=False
    for d in p.get_devices_for_type('METAL'): d.use=d.type=='METAL'; ok|=d.use
    return ok
def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s=bpy.context.scene; s.render.engine='CYCLES'; s.cycles.device='GPU' if gpu() else 'CPU'; s.render.threads_mode='AUTO'
    s.view_settings.view_transform='Filmic'; s.view_settings.look='Medium Contrast'
    return s
def mesh(name,V,keep,mats,smooth=True,sub=0):
    """keep = list of material names of the model to take as one object"""
    want=[MATS.index(m) for m in keep]; fsel=np.flatnonzero(np.isin(M,want))
    li=np.concatenate([np.arange(ST[f],ST[f]+L[f]) for f in fsel]); vi=FI[li]; used,inv=np.unique(vi,return_inverse=True)
    me=bpy.data.meshes.new(name); W=world(V)[used]
    me.vertices.add(len(W)); me.vertices.foreach_set('co',W.astype(np.float32).ravel())
    me.loops.add(len(inv)); me.loops.foreach_set('vertex_index',inv.astype(np.int32))
    ls=L[fsel]; me.polygons.add(len(ls)); me.polygons.foreach_set('loop_start',np.concatenate([[0],np.cumsum(ls)[:-1]]).astype(np.int32))
    me.polygons.foreach_set('material_index',np.array([want.index(m) for m in M[fsel]],np.int32) if len(mats)>1 else np.zeros(len(ls),np.int32))
    uv=me.uv_layers.new(name='uv'); uv.data.foreach_set('uv',VT[FTI[li]].ravel())
    me.update(calc_edges=True); me.validate()
    if smooth: me.polygons.foreach_set('use_smooth',np.ones(len(ls),bool))
    for m in mats: me.materials.append(m)
    o=bpy.data.objects.new(name,me); bpy.context.scene.collection.objects.link(o)
    if sub: md=o.modifiers.new('sub','SUBSURF'); md.levels=md.render_levels=sub
    return o,used
def cam(loc,look,lens,res):
    c=bpy.data.cameras.new('c'); o=bpy.data.objects.new('c',c); bpy.context.scene.collection.objects.link(o); o.location=loc
    from mathutils import Vector
    o.rotation_euler=(Vector(look)-Vector(loc)).to_track_quat('-Z','Y').to_euler(); c.lens=lens; c.clip_end=1000; s=bpy.context.scene; s.camera=o; s.render.resolution_x=s.render.resolution_y=res; return o
def area(loc,look,size,power,col=(1,1,1)):
    from mathutils import Vector
    l=bpy.data.lights.new('a','AREA'); l.energy=power; l.size=size; l.color=col; o=bpy.data.objects.new('a',l); bpy.context.scene.collection.objects.link(o); o.location=loc; o.rotation_euler=(Vector(look)-Vector(loc)).to_track_quat('-Z','Y').to_euler(); return o
def render(p,spp=48,alpha=False):
    s=bpy.context.scene; s.cycles.samples=spp; s.cycles.use_denoising=True; s.cycles.denoiser='OPENIMAGEDENOISE'; s.render.film_transparent=alpha; s.render.filepath=p; s.render.image_settings.file_format='PNG'; s.render.image_settings.color_mode='RGBA' if alpha else 'RGB'; t=time.time(); bpy.ops.render.render(write_still=True); print('render',p,round(time.time()-t,1),'s')
