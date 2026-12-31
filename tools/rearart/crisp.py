"""Redraws the rear car art larger with clean edges: a coherence-enhancing shock filter pulls each soft edge into a sharp, smooth line."""
import sys, numpy as np, cv2
from PIL import Image
def run(src, dst, up=4, out=(1200,880), sig=7, stri=9, blend=0.6, it=5):
    im=np.asarray(Image.open(src).convert('RGBA')).astype(np.float32)
    al=im[...,3:]/255; pm=np.concatenate([im[...,:3]*al, im[...,3:]],-1)
    h,w=al.shape[:2]; a=np.clip(cv2.resize(pm,(w*up,h*up),interpolation=cv2.INTER_CUBIC),0,255)
    for i in range(it):
        g=(a[...,:3]@np.array([.299,.587,.114],np.float32))*0.75+a[...,3]*0.25
        g=g.astype(np.float32)
        e=cv2.cornerEigenValsAndVecs(g,stri,3).reshape(g.shape[0],g.shape[1],3,2); x,y=e[:,:,1,0],e[:,:,1,1]
        gxx=cv2.Sobel(g,cv2.CV_32F,2,0,ksize=sig); gxy=cv2.Sobel(g,cv2.CV_32F,1,1,ksize=sig); gyy=cv2.Sobel(g,cv2.CV_32F,0,2,ksize=sig)
        gvv=x*x*gxx+2*x*y*gxy+y*y*gyy; m=gvv<0
        k=np.ones((3,3),np.uint8); er=cv2.erode(a,k); di=cv2.dilate(a,k)
        t=np.where(m[...,None],di,er); a=a*(1-blend)+t*blend
        a=cv2.GaussianBlur(a,(0,0),0.6)
    a=cv2.resize(a,out,interpolation=cv2.INTER_AREA)
    A=np.clip(a[...,3:],0,255); rgb=np.where(A>0.5,a[...,:3]/np.maximum(A/255,1e-3),0)
    r=np.clip(np.round(np.concatenate([rgb,A],-1)),0,255).astype(np.uint8); Image.fromarray(r).save(dst); return r
if __name__=='__main__': run(sys.argv[1],sys.argv[2])
