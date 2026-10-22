import pickle, sys
from collections import deque
top=pickle.load(open('top.pkl','rb'))
X0,X1,Z0,Z1=-215,-15,75,235
TH=int(sys.argv[1]) if len(sys.argv)>1 else 71
NAT=('grass_block','short_grass','tall_grass','dirt','sunflower','poppy','dandelion','oxeye_daisy','azure_bluet','cornflower','fern','large_fern','rose_bush','lilac','peony','sand','gravel')
def kind(p):
    if p not in top: return 'void'
    y,n=top[p]
    if 'leaves' in n or n.endswith('_log') or n=='water': return 'free'
    if n not in NAT: return 'built'
    return 'bank' if y>=TH else 'free'
inb=lambda p: X0<=p[0]<=X1 and Z0<=p[1]<=Z1
out=set(); q=deque([(X0,Z0)])
seed=[(x,z) for x in range(X0,X1+1) for z in (Z0,Z1)]+[(x,z) for z in range(Z0,Z1+1) for x in (X0,X1)]
q=deque(seed)
while q:
    p=q.popleft()
    if p in out or not inb(p) or kind(p) in ('bank','built'): continue
    out.add(p); x,z=p; q.extend([(x+1,z),(x-1,z),(x,z+1),(x,z-1)])
print('plot cell (-60,150) outside?', (-60,150) in out, '| (-120,140)?', (-120,140) in out)
# 바깥이 아닌 칸 중 광장과 이어진 덩어리(4방향)
comp=set(); q=deque([(-60,150)])
while q:
    p=q.popleft()
    if p in comp or p in out or not inb(p): continue
    comp.add(p); x,z=p; q.extend([(x+1,z),(x-1,z),(x,z+1),(x,z-1)])
xs=[p[0] for p in comp]; zs=[p[1] for p in comp]
print('comp',len(comp),'x',min(xs),max(xs),'z',min(zs),max(zs))
pickle.dump((comp,out),open('comp.pkl','wb'))
