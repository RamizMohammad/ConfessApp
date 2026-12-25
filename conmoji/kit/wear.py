"""Hats, earrings and clothes. World space (x, −z, y), cm. Solids are cut out of the space round head and body once (prepare step) and kept as meshes."""
from cloth import *
from glasses import sweep,pmat
from skin import *
from hair import tex,V3,curve
from space import sample
G0=dict(o=np.array([-15.5,-19.,-2.]),n=(156,171,136),h=.2)
class HVol(Vol):
    """Distance to the bare head on a fine grid (hats)."""
    def __init__(s,key='head',o=(-15.5,-18.5,-1.),size=(31,33,25),h=.2):
        s.h=h; s.o=np.array(o,float); s.n=np.array([int(a/h)+1 for a in size]); p=f'{HERE}/cache/hv_{key}.npz'
        s.x,s.y,s.z=[(s.o[i]+h*np.arange(s.n[i])).astype(np.float32).reshape([-1 if j==i else 1 for j in range(3)]) for i in range(3)]
        if os.path.exists(p): s.d=np.load(p)['d'].astype(np.float32); return
        t=Surf(V0).t; H=.75; n=[int(np.ceil(k*h/H))+1 for k in s.n]; g=np.stack(np.meshgrid(*[s.o[i]+H*np.arange(n[i]) for i in range(3)],indexing='ij'),-1).reshape(-1,3); d=np.empty(len(g),np.float32)
        for i,q in enumerate(g): l,m,_,r=t.find_nearest(Vector(q)); d[i]=r if (Vector(q)-l).dot(m)>=0 else -r
        from scipy.ndimage import map_coordinates as MC; c=np.stack(np.meshgrid(*[np.arange(k)*h/H for k in s.n],indexing='ij')); s.d=MC(d.reshape(n),c.reshape(3,-1),order=3,mode='nearest').reshape(s.n).astype(np.float32); np.savez_compressed(p,d=s.d.astype(np.float16))
def ell(s,c,r): 
    q=np.sqrt(((s.x-c[0])/r[0])**2+((s.y-c[1])/r[1])**2+((s.z-c[2])/r[2])**2); g=np.sqrt(((s.x-c[0])/r[0]**2)**2+((s.y-c[1])/r[1]**2)**2+((s.z-c[2])/r[2]**2)**2); return q*(q-1)/np.maximum(g,1e-3)
def tilt(s,z0,k=0.,side=0.): return s.z-(z0+k*(s.y+8.)+side*s.x)                                  # height above a plane that is z0 high over the forehead
def lin3(h): return tuple(lin(h))
def knit(name,col,rib=0.,u=.52,v=.46):
    """Wool with real stitches: little Vs in columns round the head."""
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; g=N(nt); b=nt.nodes['Principled BSDF']; b.inputs['Roughness'].default_value=.95; b.inputs['Specular IOR Level'].default_value=.12; b.inputs['Sheen Weight'].default_value=.55; b.inputs['Sheen Roughness'].default_value=.5; b.inputs['Sheen Tint'].default_value=(*[min(1,c*1.6+.05) for c in col],1)
    tc=g.new('ShaderNodeTexCoord'); sp=g.new('ShaderNodeSeparateXYZ'); g.lk(tc.outputs['Object'],sp.inputs[0]); X,Y,Z_=sp.outputs; a=g.mul(g.m('ARCTAN2',X,g.mul(Y,-1.)),9./u); c=g.m('ABSOLUTE',g.sub(g.m('FRACT',a),.5)); w=g.m('FRACT',g.add(g.m('DIVIDE',Z_,v),g.mul(c,1.5))); lp=g.m('SINE',g.mul(w,math.pi)); mid=g.rng(c,.5,.28); h=g.add(g.mul(lp,g.add(.35,g.mul(mid,.65))),g.mul(g.noise(tc.outputs['Object'],14.,3,.7),.55))
    bp=g.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=.85; bp.inputs['Distance'].default_value=.10; g.lk(h,bp.inputs['Height']); g.lk(bp.outputs[0],b.inputs['Normal']); k=g.add(.52,g.mul(h,.55)); cc=g.new('ShaderNodeCombineColor'); [g.lk(g.mul(k,float(col[i])),cc.inputs[i]) for i in range(3)]; g.lk(cc.outputs[0],b.inputs['Base Color']); return m
def canvas(name,col,scale=20.,rough=.88,bump=.35,sheen=.12,pattern=None,lumps=2.):
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; g=N(nt); b=nt.nodes['Principled BSDF']; b.inputs['Roughness'].default_value=rough; b.inputs['Specular IOR Level'].default_value=.2; b.inputs['Sheen Weight'].default_value=sheen; tc=g.new('ShaderNodeTexCoord'); P=tc.outputs['Object']; n=g.noise(P,scale,3,.65); bp=g.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=bump; bp.inputs['Distance'].default_value=.05; g.lk(g.add(n,g.mul(g.noise(P,.8,3,.5),lumps)),bp.inputs['Height']); g.lk(bp.outputs[0],b.inputs['Normal'])
    k=g.add(.86,g.mul(n,.28)); cc=g.new('ShaderNodeCombineColor'); [g.lk(g.mul(k,float(col[i])),cc.inputs[i]) for i in range(3)]; g.lk(cc.outputs[0] if pattern is None else pattern(g,P,cc.outputs[0]),b.inputs['Base Color']); return m
def strap(name,P,Nn,w,th,mat,wr=0.,seed=0,m=22,edge=.35):
    """A strip of cloth along a path: P (k,3), Nn outward, half width w, thickness th, wr = lengthwise folds."""
    P=np.asarray(P,float); k=len(P); T=unit(np.gradient(P,axis=0)); Nn=unit(np.asarray(Nn,float)-(np.sum(Nn*T,1))[:,None]*T); B=np.cross(T,Nn); v=np.linspace(-1,1,m); w=np.broadcast_to(w,(k,)); th=np.broadcast_to(th,(k,)); r=np.random.default_rng(seed); ph=r.uniform(0,6.28,4); s=np.linspace(0,1,k)[:,None]; f=wr*(.55*np.sin(v*5.+ph[0]+s*2.2)+.35*np.sin(v*11.+ph[1]-s*3.1)+.2*np.sin(v*17+ph[2]+s*5)); pr=(1-np.abs(v)**3.)**edge; q=P[:,None]+B[:,None]*(v[None]*w[:,None])[...,None]+Nn[:,None]*((pr[None]*(th[:,None]+f)))[...,None]; F=[(i*m+j,i*m+j+1,(i+1)*m+j+1,(i+1)*m+j) for i in range(k-1) for j in range(m-1)]; return solid(name,q.reshape(-1,3),F,mat,sub=1)
# ── hats ──
def beanie():
    kn=knit('knit',lin3('#A63A2C')); cu=knit('cuff',lin3('#8E2F24'),v=.5)
    def make():
        s=HVol(); a=np.arctan2(s.x,-(s.y-.3)); d=GF(s.d,3.5); hz=tilt(s,8.9,-.10); up=np.clip(hz/7.5,0,1); f=d-(.62+1.15*up**1.6); f=f-.20*np.sin(a*3+.8)*up*np.clip(1.4-up,0,1)-.10*np.sin(a*5+2)*up; f=smax(f,-hz,.15); c=np.sqrt(np.maximum(np.abs(d-.92)-.16,0)**2+np.maximum(np.abs(hz-1.85)-1.75,0)**2)-.24; c=c-.085*np.abs(np.sin(a*30)); return [s.mesh(f.astype(np.float32),'dome',kn),s.mesh(c.astype(np.float32),'cuff',cu)]
    out=kept('beanie',make,[kn,cu]); rng=np.random.default_rng(3); n=5200; d=unit(rng.normal(0,1,(n,3))); c=np.array([.2,.6,17.35]); t=np.linspace(0,1,7)[None,:,None]; q=c+d[:,None]*(.2+1.62*rng.uniform(.82,1.04,(n,1,1))*t)+rng.normal(0,.10,(n,1,3))*t**2; out.append(strands('pom',q,rng.uniform(.018,.028,n),.6,plain('wool',(.80,.76,.70),.95,spec=.1),.5)); return out
def cap():
    navy=lin3('#24405F'); c=canvas('cap',navy,24.); b=canvas('bill',tuple(v*.92 for v in navy),24.); st=plain('stitch',tuple(v*1.9+.02 for v in navy),.8)
    def make():
        s=HVol('cap',(-15.5,-21.,-1.),(31,36,25)); d=GF(s.d,3.); a=np.arctan2(s.x,-(s.y-.4)); hz=smax(tilt(s,9.55,-.17),s.z-(9.72-.050*s.x**2),.5); up=np.clip(hz/6.5,0,1); f=smin(d-.62,ell(s,(0,.3,9.4),(8.5,9.75,7.5)),1.6); f=f+.055*np.exp(-(np.sin(a*3)*9./.16)**2)*(hz>.2); f=smax(f,-hz,.12)
        zb=9.75-.052*s.x**2-.185*np.clip(-(s.y+8.6),0,9)**1.25; rr=np.sqrt((s.x/7.7)**2+((s.y+7.6)/9.4)**2)-1; p=smax(np.abs(s.z-zb)-.16,rr*8.,.12); p=smax(p,s.y+7.2,.2); p=smax(p,-(d-.45),.1); return [s.mesh(f.astype(np.float32),'dome',c),s.mesh(p.astype(np.float32),'bill',b)]
    out=kept('cap',make,[c,b]); bpy.ops.mesh.primitive_uv_sphere_add(segments=32,ring_count=16,radius=1,location=(0,.35,16.85)); o=bpy.context.object; o.scale=(.62,.62,.30); o.data.materials.append(c); out.append(o)
    for k in range(3):                                      # rows of stitching on the visor
        r=.90-.10*k; t=np.linspace(-1.05,1.05,60); x=7.7*r*np.sin(t*1.25); y=-7.6-9.4*r*np.cos(t*1.25); z=9.75-.052*x**2-.185*np.clip(-(y+8.6),0,9)**1.25; ok=y<-9.4; 
        for sg in(1,-1): out.append(sweep('st',np.stack([x,y,z+sg*.175],1)[ok],.022,.022,st,False))
    return out
def cyl(name,c,r,t,mat,axis,bev=.25,seg=72):
    bpy.ops.mesh.primitive_cylinder_add(vertices=seg,radius=r,depth=t,location=c); o=bpy.context.object; o.name=name; o.rotation_euler=Vector(axis).to_track_quat('Z','Y').to_euler(); d=o.modifiers.new('b','BEVEL'); d.width=bev; d.segments=6; o.data.polygons.foreach_set('use_smooth',np.ones(len(o.data.polygons),bool)); o.data.materials.append(mat); return o
def headphones():
    k=pmat('shell',(.018,.018,.021),.34,coat=.15); pad=plain('leather',(.028,.026,.026),.55,spec=.4,bump_=(9.,.3)); al=pmat('alu',(.62,.62,.64),.28,1.); out=[]; t=np.linspace(-1,1,70); a=t*1.62; P=np.stack([10.15*np.sin(a)*(1-.03*np.cos(a)),.2-.0*a,6.4+11.9*np.cos(a)-.3],1); U=unit(np.stack([0*a,np.ones_like(a),0*a],1)); w=.55+1.05*np.exp(-(t/.62)**4); out.append(sweep('band',P,w,.20,k,False,up=U)); mid=np.abs(t)<.60; Q=P-unit(np.stack([np.sin(a),0*a,np.cos(a)],1))*.32; out.append(sweep('cush',Q[mid],w[mid]*.92,.26,pad,False,up=U[mid]))
    for q in(-1,1):
        ax=unit(np.array([q*1.,-.20,-.05])); c=np.array([q*9.15,-.35,2.9]); out+=[cyl('pad',c-ax*.55,3.45,1.7,pad,ax,.75),cyl('cup',c+ax*1.0,3.35,1.5,k,ax,.55),cyl('ring',c+ax*1.62,2.55,.35,al,ax,.10),cyl('cap',c+ax*1.74,2.36,.35,k,ax,.12)]; out.append(sweep('arm',np.array([[q*10.05,.2,8.2],[q*10.25,.1,6.6],[q*10.35,-.1,5.0],[q*10.45,-.3,3.6]]),.55,.13,al,False,up=np.array([0,1.,0])))
    return out
def onhead(s_az,z,off,F,k=80):
    """Points round the head at given heights, lifted off the skull."""
    a=np.radians(s_az); d=np.stack([np.sin(a),-np.cos(a),0*a],1); P=np.zeros((len(a),3)); 
    for i in range(len(a)):
        lo,hi=4.,16.
        for _ in range(26):
            m=(lo+hi)/2; p=np.array([d[i,0]*m,.3+d[i,1]*m,z[i]]); 
            if F.dist(p[None])[0]<off[i]: lo=m
            else: hi=m
        P[i]=[d[i,0]*hi,.3+d[i,1]*hi,z[i]]
    return P,unit(d+np.array([0,0,.18])*(np.clip(z-5,0,8)/8)[:,None])
def smooth_field():                                        # the skull without ears, for bands that go over hair
    F=Field(shape(),'mean'); F.d=blur(F.d,2.2); F.g=np.stack(np.gradient(F.d,F.h),0); return F
def headband():
    m=canvas('jersey',lin3('#7FA58B'),16.,.9,.3,.3); F=smooth_field(); out=[]; az=np.linspace(-150,150,120); z=lambda a,o: 9.95+o-(1-np.cos(np.radians(a)))*3.1
    for s in(-1,1):                                         # two halves that cross over the forehead
        c=np.exp(-(az/13.)**2); o=s*(.95-1.75*ss(-26,26,az*s)*0)*(1-1.0*c)+s*np.sin(np.radians(az))*0; P,Nn=onhead(az,z(az,o),.62+.42*c*(1 if s>0 else .35)+0*az,F); out.append(strap('hb',P,Nn,1.12-.30*c,.24+.10*c,m,.07,s+3))
    P,Nn=onhead(np.zeros(20),np.linspace(8.35,11.7,20),np.full(20,1.0),F); out.append(strap('knot',P,np.tile([0,-1.,.12],(20,1)),.85,.42,m,.09,7)); return out
def bucket():
    m=canvas('bucket',lin3('#7E9C86'),22.,.92,.45,.15)
    def make():
        s=HVol('bucket',(-17.5,-19.5,1.),(35,39,20)); r=np.sqrt(s.x**2+((s.y-.3)*.90)**2); hz=s.z-9.2+.07*(s.y+8.5); k=np.clip(hz/6.6,0,1); f=(r-(9.15-1.15*k**1.5))*.97; f=smax(f,s.z-15.9+.012*r**2,1.1); f=smax(f,-hz,.1); a=np.arctan2(s.x,-(s.y-.3)); zb=9.6-.07*(s.y+8.5)-.86*np.clip(r-8.9,0,9)+.24*np.sin(a*3+.6)*np.clip(r-9.4,0,2.4)/2.4; br=np.maximum(np.abs(s.z-zb)*.76-.13,0); br=smax(np.abs(s.z-zb)*.76-.20,r-12.55,.25); br=smax(br,-(r-8.4),.1); f=smin(f,br,.35)
        for q in(9.9,10.6,11.3,12.0): f=f+.045*np.exp(-((r-q)/.085)**2)*(s.z<zb+.6)
        f=f+.07*np.exp(-((hz-.75)/.10)**2)*(r<9.7)*(r>8); f=f+.06*np.exp(-((np.abs(s.x)-.0)/.12)**2)*(s.y<0)*0; return [s.mesh(f.astype(np.float32),'bucket',m,.6)]
    return kept('bucket',make,[m])
def beret():
    m=canvas('felt',lin3('#7E2436'),34.,1.,.45,.10,lumps=.35)
    def make():
        s=HVol('beret',(-18.,-16.,4.),(33,31,17)); d=GF(s.d,3.); c,q=math.cos(.20),math.sin(.20); X=(s.x+1.75)*c+(s.z-13.1)*q; Z_=-(s.x+1.75)*q+(s.z-13.1)*c; Z_=Z_+.020*np.clip(-X-3.,0,9)**2; r=np.sqrt((X/10.0)**2+((s.y-.6)/10.1)**2+(Z_/np.where(Z_>0,3.3,2.9))**2); f=(r-1)*3.0; a=np.arctan2(X,-(s.y-.6)); f=f-.10*np.sin(a*7+1.)*np.clip(r-.5,0,.5)*2*(Z_<.6)-.06*np.sin(a*13)*np.clip(r-.5,0,.5)*2*(Z_<.2)
        hz=tilt(s,9.7,-.13,.02); f=smin(f,smax(d-.85-.10*np.clip(hz,0,4),np.abs(hz-2.4)-2.6,.5),2.4); rim=smax(np.abs(d-.70)-.14,np.abs(hz-.50)-.50,.14); f=smax(f,-hz-.0,.12); f=smin(f,rim,.12); return [s.mesh(f.astype(np.float32),'beret',m,.9)]
    out=kept('beret',make,[m]); out.append(sweep('stem',np.array([[-1.95,.4,16.1],[-1.9,.35,16.65],[-1.75,.3,17.0]]),.13,.13,m,False)); return out
def petals(c,r,face,n,col,rng,cup=.35,w=.62,lay=1,tw=0.,hue=.0):
    """A ring of thin curved petals round c, looking along `face`."""
    f=unit(np.asarray(face,float)); a=unit(np.cross(f,[.1,.2,1.])); b=np.cross(f,a); V=[];F=[]; u=np.linspace(0,1,7); v=np.linspace(-1,1,5)
    for l in range(lay):
        R=r*(1-.27*l); 
        for i in range(n):
            t=2*np.pi*(i+.5*(l%2))/n+tw+rng.uniform(-.08,.08); e=np.cos(t)*a+np.sin(t)*b; g=np.cross(f,e); k0=len(V); cu=cup+.42*l+rng.uniform(-.08,.08)
            for x in u:
                wd=w*R*np.sin(np.pi*np.clip(.12+.80*x,0,1))**.8*(1.25/ max(1,n/5))
                for y in v: V.append(c+e*(R*x*np.cos(cu*x))+f*(R*x*np.sin(cu*x)+.10*R*(y*y)*x+.03*R*l)+g*(y*wd))
            F+=[(k0+i_*5+j,k0+i_*5+j+1,k0+(i_+1)*5+j+1,k0+(i_+1)*5+j) for i_ in range(6) for j in range(4)]
    m=plain('petal',col,.6,.35,(.10,.06,.05),spec=.25); return solid('petal',V,F,m,sub=1)
def flowercrown():
    F=smooth_field(); rng=np.random.default_rng(5); out=[]; leaf=plain('leaf',(.075,.16,.060),.5,.2,(.05,.09,.03)); az=np.linspace(-118,118,90); z=11.0-(1-np.cos(np.radians(az)))*2.9; P,Nn=onhead(az,z,np.full(90,.95),F); out.append(sweep('vine',P,.12,.12,plain('vine',(.10,.13,.05),.7),False))
    C=[(.78,.36,.42),(.86,.82,.74),(.80,.50,.26),(.70,.20,.30),(.86,.70,.62)]; places=np.linspace(-100,100,13)+rng.uniform(-3,3,13)
    for i,a in enumerate(places):
        zz=11.0-(1-math.cos(math.radians(a)))*2.9+rng.uniform(-.35,.5); p,nn=onhead(np.array([a]),np.array([zz]),np.array([1.25]),F); p,nn=p[0],unit(nn[0]+rng.normal(0,.16,3)+np.array([0,-.12,.10])); big=i%2==0; r=1.75 if big else 1.18
        if big: out.append(petals(p,r,nn,6,C[i//2%5],rng,.30,.66,4,rng.uniform(0,6)))
        else: out.append(petals(p,r,nn,13,(.86,.84,.78),rng,.12,.40,2,rng.uniform(0,6))); bpy.ops.mesh.primitive_uv_sphere_add(segments=20,ring_count=12,radius=.36,location=tuple(p+nn*.18)); o=bpy.context.object; o.data.materials.append(plain('mid',(.78,.48,.07),.8,bump_=(12.,.6))); out.append(o)
        for s in(-1,1):
            t=unit(np.cross(nn,[0,0,1.]))*s; d=unit(t+np.array([0,0,rng.uniform(-.7,.9)])); k=9; L=rng.uniform(1.9,2.7); u=np.linspace(0,1,k); c=p-nn*.25+d*(L*u)[:,None]*1.1+nn*(.35*np.sin(u*2.4))[:,None]; g=np.cross(nn,d); w=.52*np.sin(np.pi*np.clip(u*.93+.04,0,1))**.85; V=np.concatenate([c-g*w[:,None]+nn*.10,c,c+g*w[:,None]+nn*.10]); out.append(solid('leaf',V,[(a_*k+j,a_*k+j+1,(a_+1)*k+j+1,(a_+1)*k+j) for a_ in range(2) for j in range(k-1)],leaf,sub=1))
    return out
def bandana():
    def pat(g,P,base):                                      # white dots and rings, like printed cotton
        n=g.new('ShaderNodeTexVoronoi'); g.lk(P,n.inputs['Vector']); n.inputs['Scale'].default_value=1.05; n.inputs['Randomness'].default_value=.35; d=n.outputs['Distance']; k=g.add(g.rng(d,.17,.12),g.mul(g.rng(d,.34,.31),g.rng(d,.24,.27))); mx=g.new('ShaderNodeMix',data_type='RGBA'); g.lk(k,mx.inputs[0]); g.lk(base,mx.inputs[6]); mx.inputs[7].default_value=(.80,.76,.70,1); return mx.outputs[2]
    m=canvas('bandana',lin3('#A3231F'),22.,.85,.3,.12,pat); F=smooth_field(); az=np.linspace(-150,150,120); z=9.7-(1-np.cos(np.radians(az)))*2.9; P,Nn=onhead(az,z,np.full(120,.60),F); out=[strap('ban',P,Nn,1.55,.20,m,.10,4,28)]; p,nn=onhead(np.array([80.]),np.array([7.4]),np.array([1.0]),F); p=p[0]
    bpy.ops.mesh.primitive_uv_sphere_add(segments=28,ring_count=18,radius=1,location=tuple(p)); o=bpy.context.object; o.scale=(.62,.85,.80); o.data.materials.append(m); o.data.polygons.foreach_set('use_smooth',np.ones(len(o.data.polygons),bool)); out.append(o)
    for (dx,dy,dz),sd in(((2.3,-.6,2.6),1),((1.9,-.4,-3.6),2)): c=curve([p,p+np.array([dx*.45,dy,dz*.30]),p+np.array([dx,dy*1.4,dz])],26); out.append(strap('tail',c,np.tile([.25,-1.,.15],(26,1)),np.interp(np.linspace(0,1,26),[0,.25,.85,1],[.35,.75,1.05,.15]),.10,m,.10,sd))
    return out
def turban(m):
    """Layers wound from both sides that cross over the forehead in a peak and go down over the tops of the ears."""
    C=np.array([0,.4,6.5]); F=smooth_field(); low=lambda a:np.interp(np.abs(a),[0,10,45,80,105,140,180],[6.,4.6,-5.,-15.5,-19.5,-24.,-26.])      # lower edge, degrees above or below C
    def lift(a,e): h=e-low(a); return .42+2.15*ss(-4.,40.,h)*(1-.42*ss(52.,92.,h))+.35*ss(30.,95.,np.abs(a))*ss(0.,30.,h)
    def at(a,e,o):
        a,e=np.radians(a),np.radians(np.clip(e,-60,89)); d=np.stack([np.sin(a)*np.cos(e),-np.cos(a)*np.cos(e),np.sin(e)],1); lo,hi=np.full(len(a),3.),np.full(len(a),17.)
        for _ in range(24): m_=(lo+hi)/2; k=F.dist(C+d*m_[:,None])<o; lo=np.where(k,m_,lo); hi=np.where(k,hi,m_)
        return C+d*hi[:,None],d
    A,E=np.meshgrid(np.linspace(-180,180,121),np.linspace(0,1,46),indexing='ij'); a=A.ravel(); e=low(a)+1.5+(89.-low(a)-1.5)*E.ravel(); P,_=at(a,e,lift(a,e)-.18); fc=[(i*46+j,(i+1)*46+j,(i+1)*46+j+1,i*46+j+1) for i in range(120) for j in range(45)]; out=[solid('core',P,fc,m,sub=1)]
    for i in range(8):
        for s in(-1,1):
            u=np.linspace(0,1,64); az=s*(158-190*u); over=np.maximum(-s*az,0); e=np.where(over>0,low(0)+over*.46,low(az))+4.6+i*9.3*(1-.10*ss(30,120,np.abs(az))); top=1. if (i%2==0)==(s>0) else 0.; o=lift(np.where(over>0,0,az),e)+.055*(8-i)+.13*top*ss(60,10,np.abs(az))-.42*ss(.88,1.,u); P,Nn=at(az,e,o); out.append(strap('wrap',P,Nn,1.20*np.interp(u,[0,.86,1],[1,1,.70])*np.cos(np.radians(np.clip(e-30,0,60)))**.3,.30,m,.075,i*2+s+1))
    return out
def ridge(t,k=.75): return 1-np.abs(np.sin(t))**k                                               # sharp valleys, soft backs: cloth that is gathered
def hijab(m):
    def make():
        from space import dressed
        s=Vol.__new__(Vol); s.h=.25; s.o=np.array([-20.,-17.,-18.]); s.n=np.array([161,125,149]); s.x,s.y,s.z=[(s.o[i]+s.h*np.arange(s.n[i])).astype(np.float32).reshape([-1 if j==i else 1 for j in range(3)]) for i in range(3)]; F=dressed(0); X,Y,Z_=np.meshgrid(s.x.ravel(),s.y.ravel(),s.z.ravel(),indexing='ij'); d=sample(F.d,F._c(np.stack([X.ravel(),Y.ravel(),Z_.ravel()],1))).reshape(s.n).astype(np.float32); hd=GF(np.where(Z_>-12,d,d),5.)-1.05; bun=ell(s,(0,5.2,8.6),(6.4,6.2,6.2)); nk=ell(s,(0,.6,-7.5),(9.0,8.2,8.8)); ch=ell(s,(0,.8,-15.5),(15.5,9.6,8.2)); f=smin(smin(hd,bun,3.),smin(nk,ch,5.),3.2); f=smin(f,d-.55,.6)
        ax=np.abs(s.x); r1=np.sqrt((s.x*1.0+3.2)**2+((s.z-1.5)*1.0)**2+(.35*s.y)**2); low=ss(-5.5,-10.5,s.z); side=ss(6.6,9.,ax)*ss(11,2,s.z); fo=low*(.62*ridge(r1*.66+.35*np.sin(s.x*.28+1),.8)+.30*ridge(r1*1.35+.8+.5*np.sin(s.x*.4),.8))+side*(1-low)*.30*ridge(ax*.95+s.y*.30+.15*s.z,.8); f=f-fo.astype(np.float32)
        e=s.z-(-10.6+.62*(s.x+1.5)-.012*(s.x+1.5)**2); st=.42*ss(-.12,.12,-e)*ss(-6.5,-8.,s.z)*(s.y<2); f=f-st.astype(np.float32)                                  # the end that is wrapped over
        z0=np.where(s.z>2.2,(s.z-2.2)/8.55,(2.2-s.z)/10.35); op=(np.abs(s.x/6.55)**2.15+np.abs(z0)**2.15)**(1/2.15)-1; f=smax(f,-np.maximum(op*6.3,(s.y+2.5)),.55); return [s.mesh(f.astype(np.float32),'hijab',m,.6)]
    return kept('hijab',make,[m])
def hood(m):
    def make():
        from space import dressed
        s=Vol.__new__(Vol); s.h=.25; s.o=np.array([-20.,-17.,-18.]); s.n=np.array([161,129,153]); s.x,s.y,s.z=[(s.o[i]+s.h*np.arange(s.n[i])).astype(np.float32).reshape([-1 if j==i else 1 for j in range(3)]) for i in range(3)]; o1=smin(ell(s,(0,2.0,6.2),(10.9,10.6,11.6)),ell(s,(0,1.3,-7.4),(10.9,10.2,10.4)),3.5); ax=np.abs(s.x); fo=.45*ridge(ax*.42+s.z*.30+.5*np.sin(s.z*.22),.9)*ss(1,-7,s.z)+.25*ridge(ax*.6-s.z*.22+s.y*.3,.9)*ss(5.,9.,ax); f=o1-fo.astype(np.float32)
        op=(np.abs(s.x/8.15)**2.2+np.abs((s.z-3.2)/np.where(s.z>3.2,10.3,14.0))**2.2)**(1/2.2)-1; inn=smin(ell(s,(0,2.0,6.2),(10.1,9.8,10.8)),ell(s,(0,1.3,-7.4),(9.9,9.2,9.8)),3.5); f=smax(f,-np.maximum(op*8.,s.y-1.),.45); f=smax(f,-inn,.2); hem=np.sqrt(np.maximum(np.abs(op*8.-.75)-.55,0)**2+np.maximum(np.abs(o1+.10)-.22,0)**2)-.20; hem=smax(hem,s.y-.5,.3); f=smin(f,hem,.25); f=smax(f,-(s.z+17.2),.3); return [s.mesh(f.astype(np.float32),'hood',m,.6)]
    return kept('hood',make,[m])
HATS={1:beanie,2:cap,3:headphones,4:headband,5:bucket,6:beret,7:hijab,8:turban,9:flowercrown,10:bandana,11:hood}
# ── earrings: hang from the lobes of the scanned ears ──
def earrings(i):
    gd=pmat('gold',(.90,.60,.22),.16,1.); sv=pmat('silver',(.78,.79,.82),.14,1.); pl=plain('pearl',(.86,.82,.77),.16,.4,(.1,.09,.08),coat=.8); out=[]
    def ball_(c,r,m,sc=(1,1,1)): bpy.ops.mesh.primitive_uv_sphere_add(segments=36,ring_count=22,radius=r,location=tuple(c)); o=bpy.context.object; o.scale=sc; o.data.polygons.foreach_set('use_smooth',np.ones(len(o.data.polygons),bool)); o.data.materials.append(m); out.append(o)
    def ring(c,R,r,m,yaw): t=np.linspace(0,2*np.pi,64,endpoint=False); q=np.stack([R*np.sin(t)*math.sin(yaw),-R*np.sin(t)*math.cos(yaw),R*np.cos(t)],1); q=np.stack([R*np.sin(t)*math.cos(yaw),R*np.sin(t)*math.sin(yaw),R*np.cos(t)],1); out.append(sweep('ring',c+q,r,r,m,True,up=np.array([-math.sin(yaw),math.cos(yaw),0])))
    for q in(-1,1):
        L_=LOBE*[q,1,1]
        if i==1: ball_(L_+[q*.16,-.16,0],.27,gd)
        elif i==4: ball_(L_+[q*.16,-.16,0],.24,sv); ball_(ear_at(q,8.7,.7),.15,sv)
        elif i==2: ring(L_+np.array([q*.42,-.25,-1.32]),1.42,.12,gd,q*.20)
        elif i==3: ball_(L_+[q*.05,-.12,0],.16,gd); out.append(sweep('wire',np.array([L_+[q*.05,-.12,-.1],L_+[q*.05,-.14,-.5],L_+[q*.05,-.14,-.8]]),.03,.03,gd,False)); ball_(L_+[q*.05,-.14,-1.18],.47,pl)
        elif i==5: ring(L_+np.array([q*.26,-.12,-.42]),.56,.11,sv,q*.25); ball_(ear_at(q,9.1,3.3),.16,sv)
    return out
LOBE=np.array([7.86,-1.02,-1.05])
def ear_at(q,x,z):
    """The front edge of the ear at a given height."""
    W=world(V0[:NS]); d=((W[:,0]-q*x)/.5)**2+((W[:,2]-z)/.4)**2; e=W[np.argsort(d)[:14]]; p=e[np.argmin(e[:,1])]; return p+np.array([0,-.08,0])

# ── clothes: what takes the outfit colour, and what keeps its own ──
def fabric(col=(.5,.5,.5),kind='jersey',name='cloth'):
    k=dict(jersey=(26.,.90,.32,.30),fleece=(15.,.98,.55,.55),cotton=(34.,.82,.30,.10),wool=(20.,.95,.60,.35))[kind]; return canvas(name,col,k[0],k[1],k[2],k[3])
def ribs(col,name='rib',n=62,s=.55):
    """Ribbed knit: ridges that run up the neck."""
    m=canvas(name,col,24.,.95,.3,.35); nt=m.node_tree; g=N(nt); b=nt.nodes['Principled BSDF']; tc=g.new('ShaderNodeTexCoord'); sp=g.new('ShaderNodeSeparateXYZ'); g.lk(tc.outputs['Object'],sp.inputs[0]); X,Y,Z_=sp.outputs; h=g.m('ABSOLUTE',g.m('SINE',g.mul(g.m('ARCTAN2',X,g.sub(1.,Y)),n))); old=b.inputs['Normal'].links[0].from_node; bp=g.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=s; bp.inputs['Distance'].default_value=.12; g.lk(h,bp.inputs['Height']); g.lk(old.outputs[0],bp.inputs['Normal']); g.lk(bp.outputs[0],b.inputs['Normal']); return m
def sheet(name,P,mat,th=.16,sub=1,closed_=False):
    n,m,_=P.shape; F=[(i*m+j,i*m+j+1,((i+1)%n)*m+j+1,((i+1)%n)*m+j) for i in range(n if closed_ else n-1) for j in range(m-1)]; o=solid(name,P.reshape(-1,3),F,mat); d=o.modifiers.new('t','SOLIDIFY'); d.thickness=th; d.offset=0
    if sub: d=o.modifiers.new('s','SUBSURF'); d.levels=d.render_levels=sub
    return o
class Skin_:                                               # distance and outward direction anywhere near the body
    def __init__(s,v): s.v=v; s.d=GF(v.d,2.); s.g=np.stack(np.gradient(s.d,v.h),0)
    def __call__(s,P): c=((P-s.v.o)/s.v.h).T; return sample(s.d,c),unit(np.stack([sample(s.g[i],c) for i in range(3)],1))
    def lay(s,P,off,free=False):                           # moves points to `off` cm above the body (or only those that are nearer)
        P=P.copy()
        for _ in range(5): d,n=s(P); e=off-d; P+=n*np.where((e>0)|(not free),e,0)[:,None]*.9
        return P
def front(S,X,Z_,off):                                      # where the cloth is, looked at from the front
    X=np.asarray(X,float); Z_=np.broadcast_to(np.asarray(Z_,float),X.shape); y=np.full(X.shape,-15.); go=np.ones(X.shape,bool)
    for _ in range(150): dd=S(np.stack([X,y,Z_],-1).reshape(-1,3))[0].reshape(X.shape); go=go&(dd>off)&(y<5.); y=y+np.where(go,np.clip((dd-off)*.6,.02,.5),0)
    return y
def onto(S,P,off): P=np.asarray(P,float).copy(); P[:,1]=front(S,P[:,0],P[:,2],off); return P
NECK={0:(1.,1.3),1:(.93,1.1),2:(1.09,1.7)}
def ringpts(b,phi,rx,ry,z): k,cy=NECK[b]; a=np.radians(phi); return np.stack([np.sin(a)*rx*k,cy-np.cos(a)*ry*k,z],-1)
def shirt_collar(b,S,mat,spread=5.6,point=-15.1,open_=1.):
    """A turned-down collar: stand inside, fall outside, two points in front."""
    n,m=121,13; u=np.linspace(-1,1,n); a=np.abs(u); phi=180-u*(158 if open_ else 170); dz={0:0.,1:.35,2:-.45}[b]; zf=np.interp(a,[0,.45,.78,1],[-7.2,-8.3,-10.3,-12.5])+dz; rr=np.interp(a,[0,.5,.85,1],[1,1.,1.04,1.12]); f=ringpts(b,phi,6.55*rr,6.7*rr,zf); zo=np.interp(a,[0,.45,.72,.88,1],[-10.6,-11.7,-12.9,-14.4,point])+dz; ro=np.interp(a,[0,.5,.8,1],[1.33,1.42,1.30,1.17]); o=ringpts(b,phi,6.55*ro,6.7*ro,zo); o[:,0]+=np.sign(u)*ss(.70,1.,a)*(spread-np.abs(o[-1,0])); v=np.linspace(0,1,m)[None,:,None]; P=f[:,None]*(1-v)+o[:,None]*v; out_=unit(P-np.array([0,NECK[b][1],0])*[1,1,0]-np.array([0,0,1])*P[...,2:]); P=P+out_*(.55*np.sin(np.pi*v**.75)); q=S.lay(P[:,2:].reshape(-1,3),.80,True).reshape(n,m-2,3); w=np.linspace(0,1,m-2)[None,:,None]; P[:,2:]=P[:,2:]*(1-ss(0,.4,w))+q*ss(0,.4,w); fall=sheet('fall',P,mat,.17)
    s=ringpts(b,phi,6.25*rr,6.4*rr,zf-2.6); s=f[:,None]*(1-v[:,:7]*2)+s[:,None]*(v[:,:7]*2); return [fall,sheet('stand',(s-np.array([0,.0,.02]))[10:-10],mat,.14)]
def _cloth(i,b,m,xm):
    s=Vol(b); S=Skin_(s); d0=GF(s.d,2.); c=climb(s,b); ax=np.abs(s.x); fr=ss(2.,-1.,s.y); out=[]; ex=[]
    if i==0:                                                # V-neck
        d=d0-.40; c=climb(s,b,front=2.6,side=-.3); vv=(s.z-(-15.3+.80*ax))*.78; o=smax(np.where(s.y<2.,vv,-9.),c+.62,.35); f=smax(d+folds(s),o,.10); f=smin(f,np.sqrt(np.maximum(np.abs(d-.05)-.04,0)**2+np.maximum(np.abs(o+.42)-.48,0)**2)-.13,.08); out.append(s.mesh(f.astype(np.float32),'top',m))
    elif i in(1,7):
        d=d0-.40; f=smax(d+folds(s),c+.62,.10); f=smin(f,band_f(d,c),.10); out.append(s.mesh(f.astype(np.float32),'top',m))
    elif i==2:                                              # hoodie
        d=d0-.95; f=smax(d+folds(s,1.7),c+.8,.3); k,cy=NECK[b]; ph=np.degrees(np.arctan2(np.abs(s.x),-(s.y-cy))); zr=np.interp(ph,[0,25,90,140,180],[-13.9,-12.9,-9.6,-7.6,-6.9])+{0:0,1:.3,2:-.4}[b]; tr=np.interp(ph,[0,20,60,90,140,180],[.95,1.25,1.75,2.15,2.7,2.9]); r=np.sqrt((s.x/(8.3*k))**2+((s.y-cy)/(7.8*k))**2); q=np.sqrt(((r-1)*8.*k-.2)**2+((s.z-zr)/1.28)**2); a=np.arctan2(s.z-zr,(r-1)*8.); fo=.22*ridge(a*1.5+ph*.035+.6,.8)*ss(15,60,ph)+.12*np.sin(ph*.11+a*2); hd=q-tr+fo; hd=smax(hd,-(np.sqrt(((r-1)*8.*k+1.25)**2+((s.z-zr-1.5)/1.5)**2)-tr*.62),.5); hd=smax(hd,-(s.d-.35),.2); f=smin(f,hd,.55); out.append(s.mesh(f.astype(np.float32),'top',m,.5))
        for q_ in(-1,1): P=np.array([[q_*2.2,-9.,z] for z in np.linspace(-13.9,-21,16)]); P[:,0]+=np.linspace(0,.5,16)*q_; P=onto(S,P,1.42); ex.append(sweep('cord',P,.17,.17,xm['cord'],False)); ex.append(cyl('eye',tuple(onto(S,[[q_*2.2,-9.,-13.7]],1.22)[0]),.36,.14,xm['steel'],S(np.array([[q_*2.2,-7.,-13.6]]))[1][0],.05,32))
    elif i==3:                                              # shirt, top button open
        d=d0-.55; vv=(s.z-(-15.6+1.05*ax))*.69; o=np.where(s.y<1.5,smax(vv,c+.3,.5),c+.3); f=smax(d+folds(s,1.25),np.where(s.y<0,vv,c+.3),.08); f=smax(f,c-.6,.1); f=smin(f,smax(np.abs(d-.10)-.10,smax(np.abs(s.x-.1)-1.45,np.maximum(vv+.0,s.y),.06),.05),.03); out.append(s.mesh(f.astype(np.float32),'top',m)); out+=shirt_collar(b,S,m)
        for z in(-16.3,-20.): p=onto(S,[[.1,-9.,z]],.86)[0]; ex.append(cyl('btn',tuple(p),.52,.16,xm['pearl'],S(p[None])[1][0],.06,40))
    elif i==4:                                              # roll neck
        d=d0-.60; f=smax(d+folds(s,1.3),c+.2,.5); t1=np.sqrt(np.maximum(np.abs(s.d-.42)-.10,0)**2+np.maximum(np.abs(c-1.6)-2.3,0)**2)-.18; t2=np.sqrt(np.maximum(np.abs(s.d-.98)-.12,0)**2+np.maximum(np.abs(c-2.35)-1.45,0)**2)-.26; t2=smin(t1,t2,.35); t2=smax(t2,s.z+{0:8.9,1:8.7,2:9.5}[b]-.18*np.clip(s.y+6,0,12),.3); f=smin(f,smax(t1,c-1.2,.3),1.1); out.append(s.mesh(f.astype(np.float32),'top',m)); out.append(s.mesh(t2.astype(np.float32),'roll',xm['rib']))
    elif i==5:                                              # kurta: band collar, placket, gold thread
        d=d0-.48; f=smax(d+folds(s,1.2),c+.05,.12); col=np.sqrt(np.maximum(np.abs(s.d-.52)-.08,0)**2+np.maximum(np.abs(c-1.05)-1.25,0)**2)-.15; col=smax(col,-smax(ax-.42,s.y,.1),.12); col=smax(col,s.z-(np.interp(s.y,[-8,-2,8],[-9.6,-7.6,-4.5]).astype(np.float32)+{0:0,1:.3,2:-.5}[b]),.1); f=smin(f,col,.18); pl=smax(np.abs(d-.10)-.12,smax(ax-1.55,np.maximum(s.y,c+.05),.08),.08); f=smin(f,pl,.04); f=f+.10*np.exp(-(s.x/.09)**2)*(s.y<0)*(c<-.2); out.append(s.mesh(f.astype(np.float32),'top',m)); t=np.linspace(16,344,100); Q=ringpts(b,t,6.,6.2,np.interp(np.abs(t-180),[0,90,164],[-6.0,-7.9,-11.4])+{0:0,1:.3,2:-.4}[b])
        for lv,off in((2.18,.74),(-.05,.72)):
            P=Q.copy(); P[:,2]-=(2.18-lv)/.72
            for _ in range(8): dd,n_=S_raw(s,P); P+=n_*(off-dd)[:,None]*.9; P[:,2]+=(lv-climb_at(P,b))*.9
            ex.append(sweep('pip',P,.10,.10,xm['gold'],False))
        for q_ in(-1,1): P=np.array([[q_*1.42,-9.,z] for z in np.linspace(-14.3 if b!=2 else -14.9,-21,24)]); ex.append(sweep('pip',onto(S,P,.76),.09,.09,xm['gold'],False))
        for z in(-15.2,-17.8): p=onto(S,[[0.,-9.,z]],.90)[0]; bpy.ops.mesh.primitive_uv_sphere_add(segments=28,ring_count=16,radius=.34,location=tuple(p)); o=bpy.context.object; o.data.polygons.foreach_set('use_smooth',np.ones(len(o.data.polygons),bool)); o.data.materials.append(xm['gold']); ex.append(o)
    elif i==6:                                              # jacket over a white tee
        d=d0-.30; g=smax(d,c+.62,.10); g=smin(g,band_f(d,c),.10); ex.append(s.mesh(g.astype(np.float32),'under',xm['white'])); d=d0-1.05; w=np.interp(s.z,[-19.,-15.,-11.,-8.5],[1.4,3.6,6.0,6.8]); f=smax(d+folds(s,1.),np.where(s.y<1.,w-ax,c+.9),.15); f=smax(f,c+.55,.2); f=smax(f,-(d0-.45),.05); out.append(s.mesh(f.astype(np.float32),'top',m)); k=NECK[b][0]
        for q_ in(-1,1):
            t=np.linspace(0,1,90); dz={0:0,1:.3,2:-.4}[b]; fx=np.interp(t,[0,.25,.6,1],[6.7,6.0,3.9,1.2]); fz=np.interp(t,[0,.25,.6,1],[-9.5,-11.3,-14.9,-19.5]); ox=np.interp(t,[0,.16,.30,.315,.40,.415,1],[8.3,9.6,10.3,10.1,8.2,11.0,3.4]); oz=np.interp(t,[0,.16,.30,.315,.40,.415,1],[-9.9,-10.9,-12.2,-12.4,-12.3,-13.1,-20.5]); v=np.linspace(0,1,13)[None,:]; X=(fx[:,None]*(1-v)+ox[:,None]*v)*k; Z_=fz[:,None]*(1-v)+oz[:,None]*v+dz; Y=front(S,X,Z_,1.12); 
            for _ in range(3): Y[1:-1]=.25*Y[:-2]+.5*Y[1:-1]+.25*Y[2:]
            P=np.stack([X*q_,Y-(.16+.42*np.sin(np.pi*np.clip(v*.75+.02,0,1))),Z_],-1); out.append(sheet('lapel',P if q_>0 else P[::-1],m,.20))
        n=61; u=np.linspace(-1,1,n); a=np.abs(u); phi=180-u*96; zf=np.interp(a,[0,1],[-6.9,-9.3]); f_=ringpts(b,phi,6.9,7.1,zf); o=ringpts(b,phi,np.interp(a,[0,1],[8.6,8.7]),9.0,np.interp(a,[0,1],[-10.2,-10.2])); v=np.linspace(0,1,10)[None,:,None]; P=f_[:,None]*(1-v)+o[:,None]*v; q=S.lay(P.reshape(-1,3),1.45,True).reshape(P.shape); out.append(sheet('neckpiece',q,m,.22))
    return out,ex
def S_raw(s,P):
    c=((P-s.o)/s.h).T
    if not hasattr(s,'g_'): s.g_=np.stack(np.gradient(GF(s.d,1.2),s.h),0)
    return sample(s.d,c),unit(np.stack([sample(s.g_[i],c) for i in range(3)],1))
def climb_at(P,b):
    class q: pass
    q.x,q.y,q.z=P.T; return climb(q,b)
KIND={0:'jersey',1:'jersey',2:'fleece',3:'cotton',4:'wool',5:'cotton',6:'wool',7:'jersey'}
def clothes(i,b,col=(.5,.5,.5)):
    """(parts in the outfit colour, parts with their own colour)"""
    m=fabric(col,KIND[i]); xm=dict(rib=ribs(col),cord=plain('cord',(.80,.77,.71),.9,bump_=(30.,.5)),steel=pmat('steel',(.6,.6,.62),.3,1.),pearl=plain('pearl',(.82,.80,.76),.2,.3,(.05,.05,.05),coat=.6),gold=pmat('goldthread',(.80,.52,.17),.38,1.),white=fabric((.78,.76,.72),'jersey','white')); own={2:['cord','steel']*2,3:['pearl']*2,5:['gold']*6,6:['white']}.get(i,[]); tm={4:[m,xm['rib']]}.get(i,[m])
    parts=[]
    def make():
        a,e=_cloth(i,b,m,xm); parts.append(len(a)); return a+e
    key=f'cloth{i}_{b}'; p=f'{HERE}/cache/mesh_{key}.npz'; na={0:1,1:1,2:1,3:3,4:2,5:1,6:4,7:1}[i]; r=kept(key,make,(tm+[tm[-1]]*na)[:na]+[xm[k] for k in own]); return r[:na],r[na:]
