"""Moves of the face's 68 landmarks (cm) → how much of each of the scan model's hundred identity shapes gives them, so a build
changes the way real faces differ. Needs ict.npz (prepare.py); only used when builds.py changes."""
from model import *
from skin import LM
def fit(delta,lam=.9,w=None):
    w=np.ones(68) if w is None else w; A=np.concatenate([ID[:,LM,i].T*w[:,None] for i in range(2)]+[lam*.055*np.eye(100)]); b=np.concatenate([delta[:,0]*w,delta[:,1]*w,np.zeros(100)]); c,*_=np.linalg.lstsq(A,b,rcond=None); return c
