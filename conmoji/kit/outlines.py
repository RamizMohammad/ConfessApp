"""Outlines the packer and the app need: lips of every mouth, how wide each jaw is at every height, where collars end."""
import sys,json; sys.path.insert(0,__import__('os').path.dirname(__import__('os').path.abspath(__file__))); from faces import *
SPAN,CZ,DIST=36.,2.,190.
def px(P): k=DIST/(DIST-P[:,2]); return np.stack([(P[:,0]*k/SPAN+.5)*720,(.5-((P[:,1]-CZ)*k)/SPAN)*720],1)
lips={}
for m in range(12):
    V=V0+pose(MOUTHS[m],'mouth'); lips[m]=px(closed(V[[LM[i] for i in range(48,60)]],120) if 0 else np.concatenate([closed(V[[LM[i] for i in range(48,60)]][:,:2],120),np.full((120,1),10.9)],1)).round(2).tolist()
# half width of face and neck by height (cm), for slimmer/fuller cheeks and for fitting beards
H=np.arange(4.,-15.1,-1.); jaw={}
for f in range(7):
    for b in range(3):
        P=(V0+build(b)+face(f))[:NS]; k=(DIST/(DIST-P[:,2]))[:,None]; Q=np.c_[P[:,0],P[:,1]-CZ]*k+[0,CZ]; C=V0[:NS]; ear=(np.abs(C[:,0])>7.32)&(C[:,1]>-3)&(C[:,1]<7.2); w=[]
        for h in H: s=~ear&(np.abs(Q[:,1]-h)<.55)&(P[:,2]>-9); w.append(round(float(np.percentile(np.abs(Q[s,0]),99.5)),2))
        fr=P[:,2]>6; jaw[f'{f}_{b}']=dict(w=w,chin=round(float(Q[(np.abs(P[:,0])<.6)&(P[:,2]>9.)&(P[:,1]<-5)][:,1].min()),2))
LMk={}
for b in range(3):
    V=V0+build(b); q=lambda i:V[LM[i]]; LMk[b]=dict(mouthw=float(q(54)[0]),lips=float(q(51)[1]-q(57)[1]),mouthy=float((q(48)[1]+q(54)[1])/2),nosew=float(q(35)[0]),nosey=float(q(30)[1]),eyeh=float(q(43)[1]-q(47)[1]),eyey=float((q(43)[1]+q(47)[1])/2),browy=float(q(24)[1]))
json.dump(dict(lips=lips,heights=H.tolist(),jaw=jaw,features=LMk,collar=[590,584,600],earlow=560,hatwidth={'1':[150,570],'2':[150,570],'5':[190,530],'6':[185,535]}),open(HERE+'/geo.json','w'))
print('chin',{k:v['chin'] for k,v in jaw.items()}); print('oval',list(zip(H.tolist(),jaw['0_0']['w']))[:20]); print(json.dumps(LMk))
# the app's own copy: jaw outlines, one line per face and build
L=['# jaw <face> <build>: x z of nine points from the ear down to the chin, cm']
for f in range(7):
    for b in range(3):
        P=(V0+build(b)+face(f))[[LM[i] for i in(16,15,14,13,12,11,10,9,8)]]; k=(DIST/(DIST-P[:,2])); L.append(f'jaw {f} {b} '+' '.join(f'{x*q:.2f} {(y-CZ)*q+CZ:.2f}' for (x,y,_),q in zip(P,k)))
open(HERE+'/faces.txt','w').write('\n'.join(L)+'\n')
