"""The few pieces of SciPy this kit needs, in plain NumPy + mathutils, so it runs inside Blender's own Python."""
import numpy as np
from mathutils.kdtree import KDTree as _K
class cKDTree:
    def __init__(s,P):
        P=np.asarray(P,float); s.dim=P.shape[1]; Q=P if s.dim==3 else np.c_[P,np.zeros(len(P))]; s.t=_K(len(Q)); ins=s.t.insert
        for i,p in enumerate(Q.tolist()): ins(p,i)
        s.t.balance()
    def query(s,P):
        P=np.asarray(P,float); Q=P if s.dim==3 else np.c_[P,np.zeros(len(P))]; f=s.t.find; r=[f(p) for p in Q.tolist()]; return np.array([a[2] for a in r]),np.array([a[1] for a in r],int)
class Spline:
    """Natural (or closed) cubic through the points; call(t) → place, call(t,1) → direction."""
    def __init__(s,t,y,closed=False):
        t=np.asarray(t,float); y=np.asarray(y,float); s.one=y.ndim==1; y=y[:,None] if s.one else y; n=len(t); h=np.diff(t); A=np.zeros((n,n)); b=np.zeros((n,y.shape[1])); d=np.diff(y,axis=0)/h[:,None]
        for i in range(1,n-1): A[i,i-1],A[i,i],A[i,i+1]=h[i-1],2*(h[i-1]+h[i]),h[i]; b[i]=6*(d[i]-d[i-1])
        if closed: A[0,0]=1; A[0,-1]=-1; A[-1,0]=2*h[0]; A[-1,1]=h[0]; A[-1,-2]=h[-1]; A[-1,-1]=2*h[-1]; b[-1]=6*(d[0]-d[-1])
        elif n>2: A[0,0],A[0,1],A[0,2]=h[1],-(h[0]+h[1]),h[0]; A[-1,-1],A[-1,-2],A[-1,-3]=h[-2],-(h[-1]+h[-2]),h[-1]            # the curve does not change where the ends begin (not-a-knot)
        else: A[0,0]=A[-1,-1]=1
        if n==3 and not closed: A[0]=[1,-1,0]; A[-1]=[0,-1,1]; b[0]=b[-1]=0
        s.t,s.y,s.h,s.m=t,y,h,np.linalg.solve(A,b)
    def __call__(s,x,nu=0):
        x=np.asarray(x,float); i=np.clip(np.searchsorted(s.t,x,side='right')-1,0,len(s.h)-1); h=s.h[i][...,None]; a=(s.t[i+1]-x)[...,None]; b=(x-s.t[i])[...,None]; m0,m1,y0,y1=s.m[i],s.m[i+1],s.y[i],s.y[i+1]
        r=(m0*a**3+m1*b**3)/(6*h)+(y0/h-m0*h/6)*a+(y1/h-m1*h/6)*b if nu==0 else (-m0*a**2+m1*b**2)/(2*h)-(y0/h-m0*h/6)+(y1/h-m1*h/6); return r[...,0] if s.one else r
def chord(p): d=np.r_[0,np.cumsum(np.linalg.norm(np.diff(p,axis=0),axis=1))]; return d/d[-1]
def curve(pts,n=240): p=np.asarray(pts,float); return Spline(chord(p),p)(np.linspace(0,1,n))
def loop(pts,n=400): p=np.vstack([pts,pts[:1]]); return Spline(chord(p),p,True)(np.linspace(0,1,n,endpoint=False))
def inside(P,poly):
    x,y=np.asarray(P,float).T; r=np.zeros(len(x),bool); a=np.asarray(poly,float); b=np.roll(a,-1,0)
    for (x0,y0),(x1,y1) in zip(a,b):
        m=(y0>y)!=(y1>y)
        if m.any(): r[m]^=x[m]<(x1-x0)*(y[m]-y0)/(y1-y0)+x0
    return r
def sample(A,c):
    """trilinear, c = 3×n in cells"""
    c=np.asarray(c,float); n=np.array(A.shape)[:,None]; c=np.clip(c,0,n-1.0001); i=c.astype(np.int32); f=(c-i).astype(np.float32); i0,i1,i2=i; f0,f1,f2=f; s=A.shape; F=A.reshape(-1); k=(i0*s[1]+i1)*s[2]+i2; q=s[1]*s[2]; r=s[2]
    return ((F[k]*(1-f2)+F[k+1]*f2)*(1-f1)+(F[k+r]*(1-f2)+F[k+r+1]*f2)*f1)*(1-f0)+((F[k+q]*(1-f2)+F[k+q+1]*f2)*(1-f1)+(F[k+q+r]*(1-f2)+F[k+q+r+1]*f2)*f1)*f0
def blur(A,s,trunc=3.5):
    A=np.asarray(A,np.float32)
    for ax in range(A.ndim):
        r=int(trunc*s+.5); k=np.exp(-.5*(np.arange(-r,r+1)/s)**2); k=(k/k.sum()).astype(np.float32); B=np.moveaxis(A,ax,0); P=np.concatenate([np.repeat(B[:1],r,0),B,np.repeat(B[-1:],r,0)]); o=np.zeros_like(B)
        for j in range(2*r+1): o+=k[j]*P[j:j+len(B)]
        A=np.moveaxis(o,0,ax)
    return A
