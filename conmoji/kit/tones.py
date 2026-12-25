"""Finds the skin colour that, lit and photographed, looks like each swatch in the studio (a little calmer on dark skin)."""
import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__))); from studio import *
SW=['#FFE0C7','#F6CBA5','#E8B184','#D39A68','#B57A4E','#94603B','#6F452A','#4E301E','#FFEBDD','#C68B5E','#E2A77F','#3A2216']
def s8(h): return np.array([int(h[i:i+2],16)/255 for i in(1,3,5)])
OWN={'#FFE0C7':(231,197,169),'#FFEBDD':(233,204,187),'#F6CBA5':(227,186,152)}      # nobody is as pale as the swatch
def want(h):
    if h in OWN: return np.array(OWN[h])/255
    c=s8(h); l=c@[.299,.587,.114]; k=np.interp(l,[.15,.35,.6,.9],[.74,.74,.80,.90]); return np.clip((l+(c-l)*k)*np.interp(l,[.15,.4,.9],[1.10,1.02,.965]),0,1)
A=np.array([lin(h) for h in SW])*.9
s=reset(); V=person(0); o=finish(head_obj(V,skin_mat(A[0])),0); [eyeball(*eye_axis(V,q),eyeball_mat(IRIS[0])) for q in(-1,1)]; light(); camera(180); rng=np.random.default_rng(0)
yy,xx=np.mgrid[0:180,0:180]; X=(xx+.5)/180*36-18; Zz=20-(yy+.5)/180*36; mask=((np.abs(X)<4.5)&(Zz>6.8)&(Zz<10.5))|((np.abs(np.abs(X)-4.2)<1.4)&(np.abs(Zz+.6)<1.6))
for it in range(3):
    for k,h in enumerate(SW):
        o.data.materials.clear(); o.data.materials.append(skin_mat(A[k])); c,a=shoot(180,12); g=grade(c)[mask].mean(0); t=want(h); 
        r=(np.where(t<=.04045,t/12.92,((t+.055)/1.055)**2.4)/np.maximum(np.where(g<=.04045,g/12.92,((g+.055)/1.055)**2.4),1e-3)); 
        if it==2: print(k,h,'want',(t*255).round().astype(int),'got',(g*255).round().astype(int),'albedo',A[k].round(3))
        else: A[k]=np.clip(A[k]*r**.9,.004,.86)
np.save(HERE+'/cache/tones.npy',A)
