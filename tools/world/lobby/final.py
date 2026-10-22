import pickle
from PIL import Image, ImageDraw, ImageFont
top=pickle.load(open('top.pkl','rb'))
comp,out=pickle.load(open('comp.pkl','rb'))
NAT=('grass_block','short_grass','tall_grass','dirt','sunflower','poppy','dandelion','oxeye_daisy','azure_bluet','cornflower','fern','large_fern','rose_bush','lilac','peony','sand','gravel')
mask=set(comp)
for _ in range(2):   # 둑 바깥 발치(높이 70)까지 — 두 번
    add=set()
    for (x,z) in mask:
        for dx in (-1,0,1):
            for dz in (-1,0,1):
                n=(x+dx,z+dz)
                if n in mask or n not in top: continue
                y,b=top[n]
                if y>=70 and (b in NAT):
                    add.add(n)
    mask|=add
rows={}
for x,z in mask: rows.setdefault(z,[]).append(x)
runs={}
for z,xl in sorted(rows.items()):
    xl.sort(); r=[[xl[0],xl[0]]]
    for x in xl[1:]:
        if x==r[-1][1]+1: r[-1][1]=x
        else: r.append([x,x])
    runs[z]=r
multi={z:r for z,r in runs.items() if len(r)>1}
print('mask',len(mask),'x',min(p[0] for p in mask),max(p[0] for p in mask),'z',min(runs),max(runs),'rows with holes',len(multi), list(multi.items())[:5])
# 줄마다 구멍은 메운다(한 줄 = 서쪽 끝 ~ 동쪽 끝) — 둑 안쪽 건물 그림자 같은 작은 틈
span={z:(r[0][0],r[-1][1]) for z,r in runs.items()}
pickle.dump(span,open('span.pkl','wb'))
# 그림
base=Image.open('lobby_map.png').convert('RGB')
X0,Z0,PX=-205,80,5
d=ImageDraw.Draw(base,'RGBA')
for z,(a,b) in span.items():
    for x in range(a,b+1):
        if (x,z) in mask:
            pass
    # 테두리 선만
    for x in (a,b):
        px,pz=(x-X0)*PX,(z-Z0)*PX
        d.rectangle([px,pz,px+PX-1,pz+PX-1],fill=(255,0,255,255))
zs=sorted(span)
for x in range(min(a for a,b in span.values()),max(b for a,b in span.values())+1):
    col=[z for z in zs if span[z][0]<=x<=span[z][1]]
    for z in (col[0],col[-1]):
        px,pz=(x-X0)*PX,(z-Z0)*PX
        d.rectangle([px,pz,px+PX-1,pz+PX-1],fill=(255,0,255,255))
base.save('lobby_area.png'); print('saved')
