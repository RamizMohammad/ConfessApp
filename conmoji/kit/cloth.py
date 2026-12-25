"""Clothes: solids cut from the space around the body, so collars, hems and seams are real edges. World space (x, −z, y), cm."""
from body import *
from space import *
def GF(a,s): from scipy.ndimage import gaussian_filter as f; return f(a,s)
class Vol:
    """Distance to the bare body (and neck) on a fine grid."""
    def __init__(s,b,h=.22):
        p=f'{HERE}/cache/vol_{b}.npz'; s.h=h; s.o=np.array([-23.,-17.,-23.]); s.n=np.array([int(46/h)+1,int(34/h)+1,int(20/h)+1])
        if os.path.exists(p): s.d=np.load(p)['d'].astype(np.float32)
        else:
            V=world(fitted(b)); F=MH['f'][MH['g']=='body']; t=BVHTree.FromPolygons([tuple(q) for q in V],[tuple(int(i) for i in q) for q in F]); H=.7; n=[int(np.ceil(k*h/H))+1 for k in s.n]; g=np.stack(np.meshgrid(*[s.o[i]+H*np.arange(n[i]) for i in range(3)],indexing='ij'),-1).reshape(-1,3); d=np.empty(len(g),np.float32)
            for i,q in enumerate(g):
                l,m,_,r=t.find_nearest(Vector(q)); d[i]=r if (Vector(q)-l).dot(m)>=0 else -r
            d=d.reshape(n); G=g.reshape(*n,3); su=Surf(person(b)); near=np.flatnonzero((np.hypot(g[:,0],g[:,1])<12)&(g[:,2]>-17)); e=np.full(len(g),9.,np.float32)
            for i in near:
                l,m,_,r=su.t.find_nearest(Vector(g[i])); e[i]=r if (Vector(g[i])-l).dot(m)>=0 else -r
            e=e.reshape(n)+7*ss(6.6,9.6,np.hypot(G[...,0],G[...,1]-1.))+7*ss(-16.8,-19.,G[...,2]); d=smin(d,e.astype(np.float32),1.6); c=np.stack(np.meshgrid(*[np.arange(k)*h/H for k in s.n],indexing='ij')); from scipy.ndimage import map_coordinates as MC; s.d=MC(d,c.reshape(3,-1),order=3,mode="nearest").reshape(s.n).astype(np.float32); np.savez_compressed(p,d=s.d.astype(np.float16))
        s.x,s.y,s.z=[(s.o[i]+h*np.arange(s.n[i])).astype(np.float32).reshape([-1 if j==i else 1 for j in range(3)]) for i in range(3)]
    def mesh(s,f,name,mat,smooth=0):
        from skimage.measure import marching_cubes
        if smooth: f=GF(f,smooth)
        v,fc,_,_=marching_cubes(np.asarray(f,np.float32),0,spacing=(s.h,)*3); return tri(name,v+s.o,fc[:,::-1],mat)
def tri(name,v,fc,mat):
        me=bpy.data.meshes.new(name); me.vertices.add(len(v)); me.vertices.foreach_set('co',v.astype(np.float32).ravel()); me.loops.add(fc.size); me.loops.foreach_set('vertex_index',fc.astype(np.int32).ravel()); me.polygons.add(len(fc)); me.polygons.foreach_set('loop_start',np.arange(0,fc.size,3,dtype=np.int32)); me.polygons.foreach_set('use_smooth',np.ones(len(fc),bool)); me.update(calc_edges=True); me.materials.append(mat); o=bpy.data.objects.new(name,me); bpy.context.scene.collection.objects.link(o); return o
def kept(key,make,mats):
    """Meshes that need SciPy/scikit-image are made once in the prepare step and read back from the cache."""
    p=f'{HERE}/cache/mesh_{key}.npz'
    if os.path.exists(p): z=np.load(p); return [tri(f'{key}_{i}',z[f'v{i}'].astype(np.float32)/1000.,np.cumsum(z[f'f{i}'].astype(np.int64)).astype(np.int32).reshape(-1,3),mats[min(i,len(mats)-1)]) for i in range(int(z['n']))]
    r=make(); d=dict(n=len(r)); dg=bpy.context.evaluated_depsgraph_get(); dg.update()
    for i,o in enumerate(r):
        me=bpy.data.meshes.new_from_object(o.evaluated_get(dg)); import bmesh; bm=bmesh.new(); bm.from_mesh(me); bmesh.ops.remove_doubles(bm,verts=bm.verts,dist=.05); bmesh.ops.triangulate(bm,faces=bm.faces); [bmesh.ops.smooth_vert(bm,verts=bm.verts,factor=.5,use_axis_x=True,use_axis_y=True,use_axis_z=True) for _ in range(3 if len(bm.verts)>9000 else 0)]; bm.to_mesh(me); bm.free(); me.calc_loop_triangles(); n=len(me.loop_triangles); v=np.empty(len(me.vertices)*3,np.float32); me.vertices.foreach_get('co',v); f=np.empty(n*3,np.int32); me.loop_triangles.foreach_get('vertices',f); d[f'v{i}']=np.round(v.reshape(-1,3)*1000).astype(np.int16); d[f'f{i}']=np.diff(f,prepend=0).astype(np.int32)
    np.savez_compressed(p,**d); return r
def smin(a,b,k): h=np.maximum(k-np.abs(a-b),0)/k; return np.minimum(a,b)-h*h*k*.25
def smax(a,b,k): return -smin(-a,-b,k)
def cloth_mat(col,name='cloth',weave=26.,rough=.9,sheen=.35,rib=None,knit=None):
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; g=N(nt); b=nt.nodes['Principled BSDF']; tc=g.new('ShaderNodeTexCoord'); P=tc.outputs['Object']; b.inputs['Base Color'].default_value=(*col,1); b.inputs['Roughness'].default_value=rough; b.inputs['Specular IOR Level'].default_value=.18; b.inputs['Sheen Weight'].default_value=sheen; b.inputs['Sheen Roughness'].default_value=.45
    h=g.add(g.mul(g.noise(P,weave,2,.6),.5),g.mul(g.noise(P,.55,3,.5),2.6)); bp=g.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=.5; bp.inputs['Distance'].default_value=.05; g.lk(h,bp.inputs['Height']); g.lk(bp.outputs[0],b.inputs['Normal']); return m
def neckhole(s,cy,cz,rx,ry,tilt):
    """An upright funnel round the neck; negative inside. cy: middle front–back, cz: height at the front, tilt: how much the back is higher."""
    e=np.sqrt((s.x/rx)**2+((s.y-cy)/ry)**2); return (e-1)*min(rx,ry)
def ring_f(s,cy,rx,ry,zc,r,tall):
    """A band lying on the neckline: zc(y) height of its middle."""
    d=(np.sqrt((s.x/rx)**2+((s.y-cy)/ry)**2)-1)*min(rx,ry); return np.sqrt(d**2+((s.z-zc)/tall)**2)-r
def collar_z(s,b,front=0.,side=0.):
    """Height of a crew neck where it meets the body, by how far front (−) or back (+)."""
    k={0:0.,1:.25,2:-.35}[b]; return np.interp(s.y,[-9,-6,-3,0,3,6,9],[-14.1+front,-13.4+front,-12.0+front*.6,-10.9+side,-10.1+side,-9.3,-8.9]).astype(np.float32)+k
def climb(s,b,front=0.,side=0.):
    """Distance along the skin from the neckline: + up the neck, − down the chest and out over the shoulder."""
    r=np.sqrt(s.x**2+(s.y-1.)**2); return .72*(s.z-collar_z(s,b,front,side))-.72*(r-{0:6.7,1:6.2,2:7.2}[b])
def folds(s,amp=1.):
    a=np.abs(s.x); w=ss(7,15,a); return (amp*w*(.16*np.sin(a*.62+s.z*.55+.6*np.sin(s.x*.3+s.y*.2))+.10*np.sin(a*.35-s.z*.9+1.3+.3*s.y))).astype(np.float32)
def band_f(d,c,tall=.72,th=.13,off=.05): return np.sqrt(np.maximum(np.abs(d-off)-.04,0)**2+np.maximum(np.abs(c)-tall,0)**2)-th
def tee(b,mat): return kept(f'tee_{b}',lambda:_tee(b,mat),[mat])
def _tee(b,mat,off=.40):
    s=Vol(b); d=GF(s.d,2.0)-off; c=climb(s,b); f=smax(d+folds(s),c+.62,.10); f=smin(f,band_f(d,c),.10); return [s.mesh(f,'tee',mat)]
