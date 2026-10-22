import sys, math, zlib
sys.argv=['x','world/dimensions/minecraft/overworld/region/r.-1.0.mca','-']
import topmap as T
data=open(sys.argv[1],'rb').read()
X0,X1,Z0,Z1=-215,-15,75,235
top={}
for cx in range(X0>>4,(X1>>4)+1):
    for cz in range(Z0>>4,(Z1>>4)+1):
        i=(cx&31)+(cz&31)*32
        off=int.from_bytes(data[i*4:i*4+3],'big')
        if not off: continue
        p=off*4096; ln=int.from_bytes(data[p:p+4],'big')
        ch=T.nbt(zlib.decompress(data[p+5:p+4+ln]))
        hm=ch.get('Heightmaps',{}).get('WORLD_SURFACE')
        if not hm: continue
        hs=T.unpack(hm,9,256)
        secs={s['Y']:s for s in ch.get('sections',[]) if 'block_states' in s}
        cache={}
        for lz in range(16):
            for lx in range(16):
                y=hs[lz*16+lx]-64-1; sy=y>>4; s=secs.get(sy); n='air'
                if s:
                    pal=s['block_states']['palette']
                    if len(pal)==1: n=pal[0]['Name']
                    else:
                        if sy not in cache:
                            cache[sy]=T.unpack(s['block_states']['data'],max(4,math.ceil(math.log2(len(pal)))),4096)
                        n=pal[cache[sy][((y&15)*16+lz)*16+lx]]['Name']
                top[(cx*16+lx,cz*16+lz)]=(y,n.split(':')[-1])
import pickle; pickle.dump(top,open('top.pkl','wb'))
def row(z):
    print('z=%d:'%z,' '.join('%d:%s%d'%(x,top[(x,z)][1][:6],top[(x,z)][0]) for x in range(-200,-20,4) if (x,z) in top))
def col(x):
    print('x=%d:'%x,' '.join('%d:%s%d'%(z,top[(x,z)][1][:6],top[(x,z)][0]) for z in range(80,230,4) if (x,z) in top))
row(150); col(-110)
