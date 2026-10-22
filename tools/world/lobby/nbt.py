import gzip, struct, sys
d = gzip.open(sys.argv[1]).read(); p = 0
def rd(n):
    global p; v = d[p:p+n]; p += n; return v
def name():
    l = struct.unpack('>H', rd(2))[0]; return rd(l).decode('utf-8','replace')
def payload(t):
    if t==1: return struct.unpack('>b',rd(1))[0]
    if t==2: return struct.unpack('>h',rd(2))[0]
    if t==3: return struct.unpack('>i',rd(4))[0]
    if t==4: return struct.unpack('>q',rd(8))[0]
    if t==5: return struct.unpack('>f',rd(4))[0]
    if t==6: return struct.unpack('>d',rd(8))[0]
    if t==7: n=struct.unpack('>i',rd(4))[0]; rd(n); return f'<{n} bytes>'
    if t==8: return name()
    if t==9:
        et=rd(1)[0]; n=struct.unpack('>i',rd(4))[0]; return [payload(et) for _ in range(n)]
    if t==10:
        o={}
        while True:
            tt=rd(1)[0]
            if tt==0: return o
            k=name(); o[k]=payload(tt)
    if t==11: n=struct.unpack('>i',rd(4))[0]; return list(struct.unpack('>%di'%n, rd(4*n)))
    if t==12: n=struct.unpack('>i',rd(4))[0]; return list(struct.unpack('>%dq'%n, rd(8*n)))
t=rd(1)[0]; name(); root=payload(t)
data=root.get('Data',root)
def find(o, path=''):
    if isinstance(o,dict):
        for k,v in o.items():
            if 'spawn' in k.lower() or k in ('GameRules','game_rules'):
                print(path+k, v if not isinstance(v,dict) or len(str(v))<600 else str(v)[:600])
            find(v, path+k+'.')
find(data)
