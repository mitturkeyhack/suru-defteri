"""Fotoğraf sayımı referans uygulaması: uygulamadaki PhotoCounter.kt ile aynı yöntem (parça parça, şekil örtüşmesiyle eleme).
Eğitimde ön etiketleme için kullanılır."""
import numpy as np, cv2, onnxruntime as ort, time
CLASSES=(18,19); NC=80
def sig(x): return 1/(1+np.exp(-x))
def infer(sess, img, S, thr):
    h,w=img.shape[:2]; s=S/max(w,h); nw,nh=max(1,round(w*s)),max(1,round(h*s))
    tw,th=((nw+31)//32)*32,((nh+31)//32)*32; px,py=(tw-nw)//2,(th-nh)//2
    c=np.full((th,tw,3),114,np.uint8); c[py:py+nh,px:px+nw]=cv2.resize(img,(nw,nh),interpolation=cv2.INTER_AREA)
    x=cv2.cvtColor(c,cv2.COLOR_BGR2RGB).astype(np.float32).transpose(2,0,1)[None]/255
    o0,o1=sess.run(None,{sess.get_inputs()[0].name:x}); o=o0[0]; P=o1[0]  # (116,N), (32,mh,mw)
    mh,mw=P.shape[1:]
    sc=o[[4+c for c in CLASSES]].max(0); k=np.where(sc>thr)[0]
    dets=[]
    # aday sayısını azalt: kutu NMS 0.7 (yalnızca birebir aynı adaylar)
    order=k[np.argsort(-sc[k])]; kept=[]
    for i in order:
        cx,cy,bw,bh=o[:4,i]; b=(cx-bw/2,cy-bh/2,cx+bw/2,cy+bh/2)
        ok=True
        for j,bj in kept:
            ix=max(0,min(b[2],bj[2])-max(b[0],bj[0])); iy=max(0,min(b[3],bj[3])-max(b[1],bj[1])); I=ix*iy
            if I/((b[2]-b[0])*(b[3]-b[1])+(bj[2]-bj[0])*(bj[3]-bj[1])-I+1e-9)>0.7: ok=False;break
        if ok: kept.append((i,b))
    for i,b in kept:
        coef=o[4+NC:,i]
        # maske sadece kutu içinde hesaplanır (proto ölçeği = girdi/4)
        x0=max(0,int(b[0]*mw/tw)); y0=max(0,int(b[1]*mh/th)); x1=min(mw,int(np.ceil(b[2]*mw/tw))); y1=min(mh,int(np.ceil(b[3]*mh/th)))
        if x1<=x0 or y1<=y0: continue
        m=sig(np.tensordot(coef,P[:,y0:y1,x0:x1],1))>0.5
        # orijinal görüntü koordinatına
        gb=[(b[0]-px)/s,(b[1]-py)/s,(b[2]-px)/s,(b[3]-py)/s]
        mb=[(x0*tw/mw-px)/s,(y0*th/mh-py)/s,(x1*tw/mw-px)/s,(y1*th/mh-py)/s]
        dets.append(dict(box=gb,score=float(sc[i]),mask=m,mbox=mb))
    return dets
def to_grid(d, ox, oy, g, G):
    """maskeyi küresel ızgaraya (1/g ölçek) yerleştir: (x0,y0,bool dizi)"""
    mb=d['mbox']; x0=int((mb[0]+ox)/g); y0=int((mb[1]+oy)/g); x1=max(x0+1,int(np.ceil((mb[2]+ox)/g))); y1=max(y0+1,int(np.ceil((mb[3]+oy)/g)))
    m=cv2.resize(d['mask'].astype(np.uint8),(x1-x0,y1-y0),interpolation=cv2.INTER_NEAREST).astype(bool)
    # kutunun dışını kırp
    b=d['box']; bx0=int((b[0]+ox)/g)-x0; by0=int((b[1]+oy)/g)-y0; bx1=int(np.ceil((b[2]+ox)/g))-x0; by1=int(np.ceil((b[3]+oy)/g))-y0
    cm=np.zeros_like(m); cm[max(0,by0):max(0,by1),max(0,bx0):max(0,bx1)]=True; m&=cm
    return (x0,y0,m)
def overlap(a,b):
    ax,ay,am=a; bx,by,bm=b
    x0=max(ax,bx); y0=max(ay,by); x1=min(ax+am.shape[1],bx+bm.shape[1]); y1=min(ay+am.shape[0],by+bm.shape[0])
    if x1<=x0 or y1<=y0: return 0
    return int((am[y0-ay:y1-ay,x0-ax:x1-ax]&bm[y0-by:y1-by,x0-bx:x1-bx]).sum())
def count_photo(sess, img, L=1920, T=640, ov=0.25, thr=0.3, g=2):
    H,W=img.shape[:2]; s=min(1,L/max(H,W)); im=cv2.resize(img,(round(W*s),round(H*s)),interpolation=cv2.INTER_AREA); h,w=im.shape[:2]
    step=int(T*(1-ov)); ys=list(range(0,max(1,h-T)+1,step)); xs=list(range(0,max(1,w-T)+1,step))
    if ys[-1]+T<h: ys.append(max(0,h-T))
    if xs[-1]+T<w: xs.append(max(0,w-T))
    cands=[]; n=0
    for y in ys:
        for x in xs:
            t=im[y:y+T,x:x+T]; n+=1; th_,tw_=t.shape[:2]
            for d in infer(sess,t,T,thr):
                b=d['box']; m=3
                if (b[0]<m and x>0) or (b[1]<m and y>0) or (b[2]>tw_-m and x+T<w) or (b[3]>th_-m and y+T<h): continue
                gm=to_grid(d,x,y,g,None); cands.append(dict(box=[b[0]+x,b[1]+y,b[2]+x,b[3]+y],score=d['score'],gm=gm))
    for d in infer(sess,im,960,thr):  # tüm kare: yakındaki büyük koyunlar
        cands.append(dict(box=d['box'],score=d['score'],gm=to_grid(d,0,0,g,None)))
    cands.sort(key=lambda d:-d['score']); kept=[]
    for d in cands:
        a=d['gm'][2].sum()
        if a<4: continue
        dup=False
        for k in kept:
            I=overlap(d['gm'],k['gm'])
            if I==0: continue
            ka=k['gm'][2].sum()
            if I/(a+ka-I)>0.5 or I/min(a,ka)>0.7: dup=True;break
        if not dup: d['area']=a; kept.append(d)
    # yoğunluk düzeltmesi: uzaklık (perspektif) hesaba katılır. Koyunun beklenen boyu,
    # görüntüdeki alt kenarının yüksekliğine göre doğrusal artar: sqrt(alan) ~ a + b*y.
    # Aykırı değerlere dayanıklı Theil-Sen ile oturtulur; beklenenin 2.2 katından büyük maske
    # birden çok koyun sayılır (tahmini).
    for d in kept: d['n']=1
    if len(kept)>=6:
        ys=np.array([d['box'][3] for d in kept]); rs=np.sqrt([d['area'] for d in kept])
        sl=[(rs[j]-rs[i])/(ys[j]-ys[i]) for i in range(len(ys)) for j in range(i+1,len(ys)) if abs(ys[j]-ys[i])>1e-3]
        b=float(np.median(sl)) if sl else 0.0; a=float(np.median(rs-b*ys))
        for d in kept:
            exp=max(1.0,a+b*d['box'][3])**2
            ratio=d['area']/exp
            if ratio>2.2: d['n']=int(min(4,round(ratio)))
    for d in kept: d['box']=[v/s for v in d['box']]
    return kept, n
