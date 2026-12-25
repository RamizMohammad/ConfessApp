"""ICT-FaceKit (MIT) → one compact npz: neutral, 100 identity offsets, expression offsets, faces, uvs, materials."""
import numpy as np, glob, os, json
R='ext/ICT-FaceKit/FaceXModel/'      # github.com/ICT-VGL/ICT-FaceKit
def verts(p):
    return np.array([l.split()[1:4] for l in open(p) if l.startswith('v ')],np.float32)
V0=verts(R+'generic_neutral_mesh.obj'); VT=[];F=[];FT=[];M=[];mats=[]
for l in open(R+'generic_neutral_mesh.obj'):
    if l.startswith('vt '): VT.append([float(x) for x in l.split()[1:3]])
    elif l.startswith('usemtl'): mats.append(l.split()[1])
    elif l.startswith('f '):
        t=[x.split('/') for x in l.split()[1:]]; F.append([int(x[0])-1 for x in t]); FT.append([int(x[1])-1 for x in t]); M.append(len(mats)-1)
L=np.array([len(f) for f in F]); print(V0.shape,len(VT),len(F),np.unique(L,return_counts=True),mats)
ident=np.stack([verts(R+f'identity{i:03d}.obj')-V0 for i in range(100)])
ex={os.path.basename(p)[:-4]:verts(p)-V0 for p in glob.glob(R+'*.obj') if not os.path.basename(p).startswith(('identity','generic'))}
np.savez_compressed('ict.npz',V0=V0,VT=np.array(VT,np.float32),FI=np.concatenate([np.array(f) for f in F]).astype(np.int32),FTI=np.concatenate([np.array(f) for f in FT]).astype(np.int32),L=L.astype(np.int32),M=np.array(M,np.int32),mats=np.array(mats),ident=ident,exn=np.array(sorted(ex)),ex=np.stack([ex[k] for k in sorted(ex)]))
print(V0.min(0),V0.max(0)); print('identity spread mm-ish',[round(float(np.abs(ident[i]).max()),3) for i in range(8)]); print(sorted(ex))
# what the scripts need every time (the hundred identity shapes are only for new builds)
z=np.load('ict.npz'); np.savez_compressed('human.npz',**{k:z[k].astype({'L':np.int8,'M':np.int8,'ex':np.float16}.get(k,z[k].dtype)) for k in z.files if k!='ident'})
