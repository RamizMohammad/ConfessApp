"""Glasses that sit on the scanned nose and ears. World space, cm."""
from strands import *
def pmat(name,col,rough=.25,metal=0.,coat=0.,trans=0.,spec=.5):
    m=bpy.data.materials.new(name); m.use_nodes=True; b=m.node_tree.nodes['Principled BSDF']; b.inputs['Base Color'].default_value=(*col,1); b.inputs['Roughness'].default_value=rough; b.inputs['Metallic'].default_value=metal; b.inputs['Coat Weight'].default_value=coat; b.inputs['Coat Roughness'].default_value=.05; b.inputs['Specular IOR Level'].default_value=spec; return m
def lens(col,top,bot,name='lens'):
    """see-through glass: tint strength at the top and bottom, plus the window it mirrors"""
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; nt.nodes.clear(); g=N(nt); o=g.new('ShaderNodeOutputMaterial'); mx=g.new('ShaderNodeMixShader'); t=g.new('ShaderNodeBsdfTransparent'); p=g.new('ShaderNodeBsdfPrincipled'); p.inputs['Base Color'].default_value=(*col,1); p.inputs['Roughness'].default_value=.05; ge=g.new('ShaderNodeNewGeometry'); sp=g.new('ShaderNodeSeparateXYZ'); g.lk(ge.outputs['Position'],sp.inputs[0]); a=g.rng(sp.outputs[2],1.2,5.4,bot,top,False); fr=g.new('ShaderNodeFresnel'); fr.inputs[0].default_value=1.45; gl=g.new('ShaderNodeBsdfGlossy'); gl.inputs['Roughness'].default_value=.02; m2=g.new('ShaderNodeMixShader'); g.lk(a,mx.inputs[0]); g.lk(t.outputs[0],mx.inputs[1]); g.lk(p.outputs[0],mx.inputs[2]); g.lk(g.mul(fr.outputs[0],.55),m2.inputs[0]); g.lk(mx.outputs[0],m2.inputs[1]); g.lk(gl.outputs[0],m2.inputs[2]); g.lk(m2.outputs[0],o.inputs[0]); return m
def outline(kind,n=96):
    t=np.linspace(0,2*np.pi,n,endpoint=False); c,s=np.cos(t),np.sin(t); se=lambda k,w,h:(w*np.sign(c)*np.abs(c)**(2/k),h*np.sign(s)*np.abs(s)**(2/k))
    if kind=='round': x,y=2.42*c,2.34*s
    elif kind=='square': x,y=se(4.4,2.62,1.98); y=y+.10*c; x=x*(1+.045*s)
    elif kind=='sun': x,y=se(3.6,2.85,2.25); y=y+.12*c; x=x*(1+.06*s)
    elif kind=='avi': k=np.clip(-s,0,1); x,y=2.92*np.sign(c)*np.abs(c)**.82-.55*k**1.6+.10*(s>0),np.where(s>0,1.55,2.72)*np.sign(s)*np.abs(s)**.86; y=y+.16*c*(s>0)
    elif kind=='cat': x,y=se(2.7,2.62,1.88); u=np.clip(c,0,1)*np.clip(s+.25,0,1); y=y+1.15*u**1.1; x=x+.62*u; y=y-.10*c*(s<0)
    else: x,y=se(3.4,2.58,1.95); y=y+.08*c
    return x,y                                             # x towards the temple
KINDS={1:('round',(.012,.012,.014),.11,.17,0,(1,1,1),0,0),2:('square',(.010,.010,.012),.17,.26,0,(1,1,1),0,0),3:('sun',(.008,.008,.010),.19,.30,0,(.010,.010,.013),.90,.72),4:('avi',(.86,.60,.24),.055,.055,1,(.055,.032,.018),.80,.42),5:('cat',(.16,.018,.030),.17,.26,0,(1,1,1),0,0),6:('half',(.018,.018,.022),.15,.20,0,(1,1,1),0,0),7:('round',(.80,.53,.22),.055,.055,1,(.62,.27,.07),.40,.30)}
def sweep(name,path,w,h,mat,closed_=True,up=None):
    """A bar with a rounded-rectangle section along a path; w along `up`, h outwards"""
    P=np.asarray(path,float); n=len(P); T=np.roll(P,-1,0)-np.roll(P,1,0) if closed_ else np.gradient(P,axis=0); T=unit(T); U=np.asarray(up,float) if up is not None else np.array([0,-1.,0]); U=np.broadcast_to(U,P.shape); B=unit(np.cross(T,U)); U=unit(np.cross(B,T)); k=14; a=np.linspace(0,2*np.pi,k,endpoint=False); cs,sn=np.sign(np.cos(a))*np.abs(np.cos(a))**.62,np.sign(np.sin(a))*np.abs(np.sin(a))**.62; w=np.broadcast_to(w,(n,)); h=np.broadcast_to(h,(n,)); V=(P[:,None]+U[:,None]*(cs[None]*w[:,None])[...,None]+B[:,None]*(sn[None]*h[:,None])[...,None]).reshape(-1,3); F=[]
    for i in range(n if closed_ else n-1):
        j=(i+1)%n
        for q in range(k): r=(q+1)%k; F.append((i*k+q,j*k+q,j*k+r,i*k+r))
    if not closed_: F+= [tuple(range(k))[::-1],tuple((n-1)*k+q for q in range(k))]
    me=bpy.data.meshes.new(name); me.from_pydata([tuple(v) for v in V],[],F); me.polygons.foreach_set('use_smooth',np.ones(len(me.polygons),bool)); me.materials.append(mat); me.update(); o=bpy.data.objects.new(name,me); bpy.context.scene.collection.objects.link(o); return o
def face_y(x):  return -11.45+.024*np.asarray(x)**2+.00040*np.asarray(x)**4                  # the curve of the front of the frame
def glasses(i,cy=3.05):
    kind,fc,rh,rw,me,lc,tp,bt=KINDS[i]; fm=pmat('frame',fc,.22 if me else .28,float(me),0 if me else .6); lm=lens(lc,tp,bt); out=[]; cx=3.28; x,y=outline(kind)
    for q in(-1,1):
        X=q*(cx+x); P=np.stack([X,face_y(X),cy+y],1); P=P if q>0 else P[::-1]
        if kind=='half': top=P[P[:,2]>cy-.15]; top=top[np.argsort(top[:,0])]; out.append(sweep('f',top,rw,rh,fm,False)); out.append(sweep('w',P,.03,.03,pmat('wire',(.6,.62,.66),.25,1.)))
        else: out.append(sweep('f',P,rw,rh,fm))
        n=len(P); c=P.mean(0); c[1]=face_y(c[0]); me_=bpy.data.meshes.new('lens'); V=[tuple(c)]; F=[]; R=8
        for a in range(1,R+1): X2=c+(P-c)*a/R; X2[:,1]=face_y(X2[:,0])-.10*(1-(a/R)**2); V+= [tuple(v) for v in X2]
        for k in range(n): F.append((0,1+k,1+(k+1)%n))
        for a in range(R-1):
            for k in range(n): F.append((1+a*n+k,1+(a+1)*n+k,1+(a+1)*n+(k+1)%n,1+a*n+(k+1)%n))
        me_.from_pydata(V,[],F); me_.polygons.foreach_set('use_smooth',np.ones(len(me_.polygons),bool)); me_.materials.append(lm); o=bpy.data.objects.new('lens',me_); bpy.context.scene.collection.objects.link(o); out.append(o)
        xm=np.abs(P[:,0]).max(); hy=cy+(.95 if kind!='avi' else 1.05)+(.45 if kind=='cat' else 0); t=np.linspace(0,1,24)[:,None]; A=np.array([q*(xm-.02),face_y(xm)+.02,hy]); B=np.array([q*7.62,-8.1,hy+.05]); C=np.array([q*8.05,-2.6,hy+.25]); D=np.array([q*8.0,-.6,hy-.1]); pth=np.vstack([(1-t)**2*A+2*t*(1-t)*(A*[1,0,0]+[q*.55,face_y(xm)+.05,hy])+t*t*B,B+(C-B)*t[1:],C+(D-C)*t[1:]]); out.append(sweep('arm',pth,.05 if me else .16 if 0 else (.06 if me else .11),.055 if me else .17,fm,False,up=np.array([q,0,0])))
    bz=cy+(.55 if kind!='avi' else .75); xi=np.abs(cx-np.abs(x).max()); t=np.linspace(-1,1,17); out.append(sweep('br',np.stack([t*(xi+.10),face_y(t*xi)-.28*(1-t*t),bz+.30*(1-t*t)],1),rw*.9 if not me else .055,rh*1.05 if not me else .055,fm,False))
    if kind=='avi': out.append(sweep('br2',np.stack([t*1.6,face_y(t*1.6)-.10*(1-t*t),cy+1.62+.12*(1-t*t)],1),.055,.055,fm,False))
    if me:                                                 # nose pads
        for q in(-1,1): bpy.ops.mesh.primitive_uv_sphere_add(segments=20,ring_count=12,radius=1,location=(q*1.02,-10.75,cy-.6)); o=bpy.context.object; o.scale=(.10,.20,.32); o.rotation_euler=(0,0,q*.5); o.data.materials.append(pmat('pad',(.8,.78,.74),.2)); out.append(o)
    return out
