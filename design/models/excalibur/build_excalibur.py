"""Excalibur | a winged sun over lapis. Build with blender -b -P build_excalibur.py."""
from pathlib import Path
from collections import defaultdict
import struct
import zlib
import math
import bpy
import numpy as np
from mathutils import Vector

ROOT = Path(__file__).resolve().parent
SIZE = 256
# All layout coordinates below are in texels, measured from the bottom left.
# The blade, leather and pommel have dedicated paintings. Small facets share
# 16 padded gradient strips, like a traditional game-art trim sheet.
SUN, GOLD, HONEY, AMBER, BRONZE, UMBER, INK, BLUE, AZURE, ICE, SKY, SEA, LAPIS, NIGHT, FLASH, PEARL = range(16)
ramps = [
    ('f4ae42','ffe894','fff9db','ffd367'),
    ('d47a20','ffbf42','ffe792','f2a236'),
    ('ad5018','df8720','ffc854','cf6c19'),
    ('85380e','ba6017','ee9524','a34912'),
    ('542216','84401b','c07527','733011'),
    ('28141b','462127','7f3a19','3e1920'),
    ('0d122a','161e3b','233453','10152c'),
    ('101d3c','183560','275480','0c2245'),
    ('16356b','225a9c','4a95cb','123170'),
    ('72daff','b9faff','f6ffff','57c9ff'),
    ('058aff','18d4ff','80f9ff','309eff'),
    ('0342ce','077ffc','12c9ff','0656e0'),
    ('081e83','113cc2','0979eb','021b8a'),
    ('030d45','071e6e','0937ab','030f4a'),
    ('0c4ced','1bb9ff','bdfdff','1b95fe'),
    ('ffde8c','fff2ac','ffffeb','ffed9e'),
]

def rgb(s):
    return np.array(list(bytes.fromhex(s)), dtype=float)

def mix(a,b,k):
    return a+(b-a)*np.clip(k,0.,1.)[...,None]

def gradient(x, stops):
    keys, colors = zip(*stops)
    colors = np.array([rgb(c) for c in colors])
    return np.stack([np.interp(x,keys,v) for v in colors.T],axis=-1)

def smooth(t):
    t=np.clip(t,0,1)
    return t*t*(3-2*t)

def line_dist(x,y,points):
    result=1e6
    for (a,b),(c,d) in zip(points,points[1:]):
        t=np.clip(((x-a)*(c-a)+(y-b)*(d-b))/((c-a)**2+(d-b)**2),0,1)
        result=np.minimum(result,np.hypot(x-a-t*(c-a),y-b-t*(d-b)))
    return result

def paint_blade(x,y):
    # A taper in the UVs keeps the two highlights separate until the last texel.
    a=x-48
    shrink=np.interp(y,[5,214,235,250],[1,1,.69,.01])
    t=np.minimum(1,abs(a)/(43*shrink))
    # Reflected horizon bands, with a different angle on each plane.
    p=(y+np.where(a<0,-.54,.46)*abs(a)+np.where(a>0,15,0)) / 245
    band=np.interp(p,[-.2,.036,.12,.195,.27,.39,.48,.62,.72,.82,.94,1.08,1.2],
                   [-44,-29,9,24,2,-10,9,23,-8,-16,15,4,-8])
    band=1.12*band+np.where(a>0,-10,3)
    band+=np.interp(p,[.15,.205,.208,.25,.28,.54,.59,.594,.64,.8,.86,.863,.91],
                    [0,-1,24,10,0,0,-6,25,0,0,19,-6,0])
    steel=gradient(t,[(0,'7894b6'),(.144,'98b5cf'),(.19,'7192b4'),(.212,'5a789f'),
                      (.218,'425e88'),(.247,'90aaca'),(.284,'b8d2e6'),(.29,'f6ffff'),
                      (.31,'deeff9'),(.48,'b9d1e6'),(.70,'8aaccd'),(.731,'7599bd'),
                      (.735,'f0fcff'),(.77,'f6ffff'),(.925,'deedf6'),(.966,'faffff'),(1,'93b3d3')])
    steel+=band[...,None] * np.array([1,.82,.60]) * np.where(t>.733,.43,1)[...,None]
    # The recess ends in a point below the lance tip.
    fade=smooth((y-205+23*t)/7.5)*(t<.29)
    tip=gradient(t,[(0,'ffffff'),(.035,'eefbff'),(.30,'cfe6fb')])
    steel=mix(steel,tip+band[...,None]*.7,fade)
    steel*= (.73+.27*smooth((y-4)/17))[...,None]
    # Paired shadow and glint on the incised rising-sun mark, then fine lozenges.
    u=abs(a)
    marks=[[(0,27),(4,36),(0,44)],[(0,35),(7,41),(3,41)],
           [(0,40),(0,64)],[(1.7,45),(4.7,48),(1.7,55)],
           [(0,63),(2,68),(0,73)],[(0,74),(0,89)],
           [(0,90),(1.9,96),(0,102)],[(0,104),(0,112)]]
    for start in (120,146,172):
        marks += [[(0,start),(2.1,start+6),(0,start+12)],[(0,start+14),(0,start+19)]]
    def cut(dy):
        return np.minimum.reduce([line_dist(u,y+dy,pts) for pts in marks])
    steel=mix(steel,rgb('f2ffff'),np.clip(1.36-cut(1.25),0,1)*.87)
    steel=mix(steel,rgb('284671'),np.clip(1.25-cut(0),0,1)*np.where(y<75,.88,.69))
    return steel

def paint_grip(x,y):
    # Leather lapped toward the ferrules. The modeled ribs follow the seams.
    a=abs(x-132)/32
    h=(y-6)%21
    hi=np.interp(a,[0,.29,.54,.8,1],[7,1,6,-3,-12])
    col=gradient(h,[(0,'080f25'),(1.35,'10142a'),(2,'1e3257'),(5,'233f75'),
                  (11,'2b4d8e'),(15,'345c98'),(17.1,'5a8cc3'),(18,'203969'),
                  (19,'101b33'),(20,'091126'),(21,'080f25')])
    col+=hi[...,None]*np.array([.4,.76,1.3])
    grain=4.9*np.sin(x*2.8-y*1.4)*np.cos(.88*y+x)+2.35*np.sin(1.32*y+x*1.9)
    col+=grain[...,None]
    # Fine thread clipped by each folded edge.
    stitch=abs(h-14.35)
    thread=smooth(1.05-stitch)*smooth((np.cos((x-132)*.98)+.28)*2.6)
    col=mix(col,rgb('c9dbea'),thread*.76)
    return col*(.55+.45*smooth(np.minimum(y-5,175-y)/9))[...,None]

def paint_badge(x,y):
    x,y=x-132,y-218
    u,v=abs(x),abs(y)
    col=gradient(np.hypot(x,y),[(0,'315482'),(11,'193867'),(24,'0b1d3d'),(33,'070d24')])
    # Concentric chasing under the raised compass rose.
    r=np.hypot(x,y)
    col=mix(col,rgb('6298ca'),smooth(1.2-abs(r-12))*.86)
    col=mix(col,rgb('ffd580'),smooth(1.25-line_dist(u,y,[(0,24),(21,1),(0,-26)]))*.91)
    return col

def write_texture(path):
    # Supersample the inlays and bleed the paintings several pixels past every cut.
    atlas=np.zeros((SIZE,SIZE,3),dtype=float)
    yy,xx=np.mgrid[0:256,0:256]
    for dx in (.125,.375,.625,.875):
        for dy in (.125,.375,.625,.875):
            x,y=xx+dx,yy+dy
            b=np.s_[:,0:96]
            atlas[b]+=paint_blade(x[b],y[b])/16
            b=np.s_[:180,96:168]
            atlas[b]+=paint_grip(x[b],y[b])/16
            b=np.s_[180:,96:168]
            atlas[b]+=paint_badge(x[b],y[b])/16
            for i,(dark,mid,light,end) in enumerate(ramps):
                b=np.s_[i*16:i*16+16,168:]
                f=(x[b]-172)/80
                h=(y[b]%16-8)/10
                t=f+h*.054
                stripe=gradient(t,[(0,dark),(.35,mid),(.63,light),(.71,light),(.95,end),(1,end)])
                atlas[b]+=stripe*(1+h*.095)[...,None]/16
    rgba=np.full((256,256,4),255,dtype=np.uint8)
    rgba[:,:,:3]=np.uint8(np.rint(np.clip(atlas,0,255)))
    # Write straight RGBA bytes, regardless of Blender's display transform.
    def chunk(typ,body):
        return struct.pack('>I',len(body))+typ+body+struct.pack('>I',zlib.crc32(typ+body))
    raw=b''.join(b'\0'+row.tobytes() for row in rgba[::-1])
    with path.open('wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n')
        f.write(chunk(b'IHDR',struct.pack('>2I5B',256,256,8,6,0,0,0)))
        f.write(chunk(b'sRGB',b'\0'))
        f.write(chunk(b'IDAT',zlib.compress(raw,9)))
        f.write(chunk(b'IEND',b''))


# Geometry is laid out in thousandths of a block. Construct one welded skin,
# with the same right-handed frame in the file and in the modeling scene.
verts, faces, coords = [], [], {}
def vertex(pt):
    k=tuple(round(float(n)/1000,8) for n in pt)
    if k not in coords:
        coords[k]=len(verts)
        verts.append(k)
    return coords[k]

def swatch(pts,style):
    # Project along the dominant plane. Keep triangles from the same panel
    # together in the atlas and maintain a four-pixel gutter on each side.
    if isinstance(style,tuple):
        style,lo,hi=style
    else:
        lo,hi=.12,.86
    arr=np.abs(np.array(pts))
    if min(p[2] for p in pts)<0<max(p[2] for p in pts):
        arr[:,2]=[p[2] for p in pts]
    n=np.abs(np.cross(arr[1]-arr[0],arr[-1]-arr[0]))
    ij=((1,2),(0,2),(0,1))[np.argmax(n)]
    p,q=arr[:,ij].T
    if np.ptp(q)>np.ptp(p)*1.1:
        p,q=q,p
    def norm(v):
        return (v-v.min())/max(.00001,np.ptp(v))
    u=174+76*(lo+(hi-lo)*norm(p))
    v=16*style+4.4+7.2*norm(q)
    return list(zip(u,v))

def panel(pts,style=GOLD,uv=None):
    if uv is None:
        uv=swatch(pts,style)
    ids=[vertex(p) for p in pts]
    assert len(pts)==len(uv) and len(set(ids))==len(ids)
    for i in range(1,len(pts)-1):
        tri=(0,i,i+1)
        faces.append(([ids[j] for j in tri],[uv[j] for j in tri]))

def bridge(a,b,colors,uv=None):
    for i in range(len(a)-1):
        ps=[a[i],a[i+1],b[i+1],b[i]]
        panel(ps,colors[i] if isinstance(colors,list) else colors, uv=uv(i,ps) if uv else None)

def blade(s,d):
    ratios=[0,.217,.29,.734,1.]
    depths=[13.3,13.35,17.5,10.45,0]
    rows=[]
    for y,w,k in [(318,55,1),(356,55,1),(1010,43,.864),(1147,36,.76),(1239,24.84,.53)]:
        row=[]
        for i,(t,z) in enumerate(zip(ratios,depths)):
            yy=y
            if y==318:
                yy=[318,267,258,278,246][i]
            if y==1147:
                yy+=[20,5,0,0,0][i]
            if y==1239:
                z=19.6*(1-t) if i<3 else z
            row.append((s*w*t,yy,d*k*z))
        rows.append(row)
    def blade_uv(i,ps):
        uv=[]
        for j,(_,y,_) in enumerate(ps):
            u=48+43*s*ratios[i+(j in (1,2))]*(.69 if y==1239 else 1.)
            uv.append((u,5+(y-224)*245/1082))
        return uv
    for a,b in zip(rows,rows[1:]):
        bridge(a,b,None,blade_uv)
    for i in range(4):
        pts=[rows[-1][i],rows[-1][i+1],(0,1306,0)]
        panel(pts,uv=blade_uv(i,pts)[:2]+[(48,250)])
    # A raised crown with three points, separated by a narrow enamel band.
    shoe=[]
    for ys,zs in [
        ([224]*5,[19,16,15,12,0]),
        ([286,241,233,250,228],[21,16,18.5,14,0]),
        ([301,252,244,264,234],[17,15,17.5,10.5,0]),
        ([314,263,254,274,242],[17.6,16,19.5,12,0])]:
        shoe.append([(s*55*t,y,d*z) for t,y,z in zip(ratios,ys,zs)])
    shoe.append(rows[0])
    for a,b,col in zip(shoe,shoe[1:],[
        [GOLD,HONEY,GOLD,HONEY],[INK,BLUE,BLUE,INK],
        [SUN,GOLD,SUN,GOLD],[AMBER,BRONZE,HONEY,AMBER]]):
        bridge(a,b,col)
    r=shoe[0]
    c0,c1,c2=(0,224,d*22),(s*58,224,d*22),(s*58,224,0)
    for i in range(4):
        panel([c0 if i<2 else c1,r[i],r[i+1]],GOLD if i<2 else SUN)
    panel([c0,c1,r[2]],GOLD)
    panel([c1,c2,r[4]],HONEY)

def section(s,d,pts):
    return [(s*x,y,d*z) for x,y,z in pts]

def hardware(s,d):
    # Each ring is a quarter of an octagonal cross section, with the end rings
    # squaring off continuously at the guard and pommel.
    def ring(y,r,depth,shape=.707107,lift=0):
        return section(s,d,[(0,y+lift,depth),(r*shape,y+.32*lift,depth*shape),(r,y,0)])
    lower=[
        (-150,31,17,1),(-142,32,26,.78),
        (-138,27.5,24,.74),(-134,27.5,24,.74),(-130,30,26,.74),
        (-121,30,26,.74),(-118,27.5,24,.73),(-115,25,23.8,.707107)]
    # The grip is centered about Y=0, including its gold end bands.
    upper=[(115,25,23.8,.707107),(118,28,24,.735),(121,30,26,.76),(127,30,26,.76),(130,34,26,1.)]
    for specs,styles in [(lower,[[SUN,GOLD],[HONEY,AMBER],[INK,INK],[SUN,GOLD],
                                 [GOLD,HONEY],[SUN,HONEY],[BRONZE,UMBER]]),
                         (upper,[[BRONZE,UMBER],[SUN,HONEY],[GOLD,HONEY],[AMBER,BRONZE]])]:
        rings=[ring(*spec) for spec in specs]
        for a,b,styles2 in zip(rings,rings[1:],styles):
            bridge(a,b,styles2)
    # Eight shallow, folded leather bands. The wrap height becomes flat at the ferrules.
    rings=[ring(-115,25,23.8)]
    ys=[6]
    for i in range(8):
        y=-115+28.75*i
        for t,radius in ((.59,27.35),(1.,25.6)):
            w=math.sin(math.pi*(i+t)/8)
            rr=radius-.60*w
            if i==7 and t==1:
                rr=25
            rings.append(ring(y+28.75*t,rr,rr-1.2,lift=10*min(1,w*2.35)))
            ys.append(6+21*(i+t))
    for j,(a,b) in enumerate(zip(rings,rings[1:])):
        def grip_uv(i,ps):
            return [(132+16*s*(i+(q in (1,2))),ys[j+(q>1)]) for q in range(4)]
        bridge(a,b,None,grip_uv)

def side(a,b,style,split=None):
    # Join opposite reliefs directly, splitting only at socket vertices.
    if a[2]<0:
        return
    c,e=(*b[:2],-b[2]),(*a[:2],-a[2])
    if split==0:
        m=(*a[:2],0)
        panel([m,a,b],style)
        panel([m,b,c],style)
        panel([m,c,e],style)
    elif split==1:
        side(b,a,style,0)
    else:
        panel([a,b,c,e],style)

def pommel(s,d):
    # Recessed enamel and a chased gilt frame, terminating in a blunt drop.
    layers=[
        [(0,-150,17),(31,-150,17),(45,-176,13),(40,-207,11),(0,-244,6)],
        [(0,-157,28),(25,-157,28),(38,-178,25),(33,-202,23),(0,-233,18)],
        [(0,-163,31),(19,-163,31),(32,-180,30),(28,-199,30),(0,-225,28)],
        [(0,-167,27),(16,-167,27),(27,-181,27),(23,-197,27),(0,-219,27)]]
    layers=[section(s,d,l) for l in layers]
    for i,style in enumerate([None,HONEY,AMBER,BRONZE]):
        if i:
            side(layers[0][i],layers[0][i+1],style,0 if i==1 else None)
    for j,styles in enumerate([[SUN,GOLD,HONEY,GOLD],[GOLD,SUN,GOLD,HONEY],[BRONZE,AMBER,BRONZE,SUN]]):
        bridge(layers[j],layers[j+1],styles)
    star=section(s,d,[(0,-170,27),(5,-184,27),(19,-189,27),(5,-194,27),(0,-214,27)])
    def enamel(i,ps):
        return [(132+x,218+(y+190)) for x,y,z in ps]
    # Split the concave panel below the side ray along its interior diagonal.
    bridge(layers[-1][:3],star[:3],None,enamel)
    bridge(star[2:4],layers[-1][2:4],None,enamel)
    bridge(layers[-1][3:],star[3:],None,enamel)
    for i,(a,b) in enumerate(zip(star,star[1:])):
        panel([a,b,(0,-189,d*34)],[SUN,GOLD,HONEY,GOLD][i])

def guard(s,d):
    rings=[
        [(0,224,22),(58,224,22),(70,207,21),(70,154,21),(34,130,26),(0,130,26)],
        [(0,219,30),(53,217,29),(64,202,28),(64,159,28),(31,135,31),(0,135,31)],
        [(0,216,28),(50,211,25),(59,198,25),(59,163,25),(28,139,28),(0,138,29)],
        [(0,215,33),(24,197,31),(55,184,30),(55,174,30),(24,157,31),(0,139,33)],
        [(0,211,38),(20,193,38),(39,181,36),(39,176,36),(20,161,38),(0,142,38)],
        [(0,208,38),(18,191,38),(26,182,38),(26,173,38),(18,163,38),(0,145,38)],
        [(0,205,34),(16,190,34),(22,181,34),(22,173,34),(16,164,34),(0,148,34)],
        [(0,194,44),(10,186,44),(13,181,44),(13,174,44),(10,169,44),(0,159,44)]]
    rings=[section(s,d,r) for r in rings]
    side(rings[0][1],rings[0][2],GOLD,0)
    side(rings[0][3],rings[0][4],AMBER,1)
    colors=[
        [SUN,GOLD,HONEY,AMBER,HONEY],
        [AMBER,BRONZE,BRONZE,HONEY,GOLD],
        [BLUE,INK,AZURE,INK,BLUE],
        [SUN,GOLD,PEARL,HONEY,GOLD],
        [GOLD,HONEY,GOLD,GOLD,SUN],
        [BRONZE,UMBER,BRONZE,AMBER,SUN]]
    for a,b,sw in zip(rings,rings[1:],colors):
        bridge(a,b,sw)
    # A single sapphire is visible through both sides of the open setting.
    # Opposing pavilion facets catch very different colors of light.
    lit=s*d<0
    choices=([(ICE,SKY),(SKY,FLASH),(SEA,LAPIS),(NIGHT,SEA),(LAPIS,SKY)] if lit else
             [(SEA,NIGHT),(SEA,LAPIS),(LAPIS,NIGHT),(SEA,FLASH),(SKY,ICE)])
    for i,(c1,c2) in enumerate(choices):
        a,b=rings[-2][i:i+2]
        c,e=rings[-1][i:i+2]
        panel([a,b,e],c1)
        panel([a,e,c],c2)
    o=(0,178,d*46)
    for i,(a,b) in enumerate(zip(rings[-1],rings[-1][1:])):
        style=([SKY,SEA,LAPIS,LAPIS,SEA] if lit else [SEA,SEA,LAPIS,NIGHT,LAPIS])[i]
        panel([a,b,o],style)


def wing(s,d):
    # Split, upswept quillons with beveled feather tips.
    outer=section(s,d,[
        (70,207,21),(91,218,17),(136,259,5),(126,219,13),(166,234,12),
        (210,269,4),(202,220,9),(177,184,12),(114,157,17),(90,158,18),(70,154,21)])
    lip=section(s,d,[
        (76,202,25),(97,213,22),(127,245,12),(115,210,19),(169,228,17),
        (205,257,9),(195,221,14),(172,192,18),(113,165,23),(91,165,24),(76,162,25)])
    for i,c in enumerate([SUN,GOLD,AMBER,GOLD,SUN,HONEY,AMBER,HONEY,AMBER,HONEY]):
        side(outer[i],outer[i+1],c)
    bridge(outer+[outer[0]],lip+[lip[0]],[SUN,PEARL,HONEY,SUN,PEARL,GOLD,HONEY,GOLD,HONEY,GOLD,GOLD])
    a,b,c,e,f,g,h,j,k,m,n=lip
    p,q=section(s,d,[(106,214,27),(84,192,28)])
    for fan,col in zip([(a,b,p),(b,c,p),(c,e,p),(e,q,p),(q,a,p),(a,n,q)],
                       [GOLD,SUN,AMBER,HONEY,GOLD,HONEY]):
        panel(fan,col)
    r,t,u,v,w,z=section(s,d,[(85,182,29),(117,201,26),(163,217,23),(196,245,14),
                             (167,204,23),(116,179,26)])
    for part,col in [
        ([q,e,t,r],SUN),([e,f,u,t],GOLD),([f,g,v,u],SUN),
        ([g,h,v],HONEY),([h,j,w,v],GOLD),([j,k,z,w],HONEY),
        ([k,m,r,z],GOLD),([m,n,r],AMBER),([n,q,r],HONEY)]:
        panel(part,col)
    # Dark fired-blue channel and raised golden shaft.
    inset=section(s,d,[(94,184,26),(118,196,23),(162,214,20),(181,229,16),
                        (165,208,20),(117,184,23)])
    bridge([r,t,u,v,w,z,r],inset+[inset[0]],[BRONZE,AMBER,HONEY,SUN,SUN,GOLD])
    a,b,c,e,f,g=inset
    i,j=section(s,d,[(118,190,24),(163,211,21)])
    for ps,style in [([a,b,i],INK),([a,i,g],BLUE),([b,c,j,i],BLUE),([i,j,f,g],AZURE),
                     ([c,e,j],INK),([j,e,f],BLUE)]:
        panel(ps,style)

def orient():
    # Propagate orientation over welded edges, then choose the positive volume.
    half=defaultdict(list)
    for i,(f,uv) in enumerate(faces):
        for a,b in zip(f,f[1:]+f[:1]):
            half[min(a,b),max(a,b)].append((i,a<b))
    links=defaultdict(list)
    for (a,b),neigh in half.items():
        assert len(neigh)==2, ('open/nonmanifold edge',verts[a],verts[b],neigh)
        (i,pa),(j,pb)=neigh
        links[i].append((j,pa==pb))
        links[j].append((i,pa==pb))
    flip={0:False}
    todo=[0]
    while todo:
        a=todo.pop()
        for b,delta in links[a]:
            r=flip[a]^delta
            if b not in flip:
                flip[b]=r
                todo.append(b)
            assert flip[b]==r
    assert len(flip)==len(faces)
    assert len(verts)-len(half)+len(faces)==2
    vol=0
    for i,(f,uv) in enumerate(faces):
        if flip[i]:
            f.reverse()
            uv.reverse()
        a,b,c=[np.asarray(verts[j]) for j in f]
        vol+=np.dot(a,np.cross(b,c))
    if vol<0:
        for f,uv in faces:
            f.reverse()
            uv.reverse()

def build():
    verts.clear()
    faces.clear()
    coords.clear()
    for s in (-1,1):
        for d in (-1,1):
            blade(s,d)
            guard(s,d)
            wing(s,d)
            hardware(s,d)
            pommel(s,d)
    print(f'Building {len(verts)} vertices and {len(faces)} triangles',flush=True)
    orient()
    mesh=bpy.data.meshes.new('Excalibur')
    mesh.from_pydata(verts,[],[f for f,uv in faces])
    mesh.update()
    assert not mesh.validate()
    mesh.shade_flat()
    uv_layer=mesh.uv_layers.new(name='Paint')
    for p,(_,uv) in zip(mesh.polygons,faces):
        for k,(u,v) in zip(p.loop_indices,uv):
            uv_layer.data[k].uv=(u/256,v/256)
    obj=bpy.data.objects.new('Excalibur',mesh)
    bpy.context.scene.collection.objects.link(obj)
    bpy.context.view_layer.objects.active=obj
    obj.select_set(True)
    return obj

def write_obj(path):
    # Explicit indices avoid coordinate conversion and MTL dependencies.
    tex={}
    polygons=[]
    normals=[]
    for indices,uv in faces:
        a,b,c=[np.asarray(verts[i]) for i in indices]
        n=np.cross(b-a,c-a)
        assert np.linalg.norm(n)>1e-12
        normals.append(n/np.linalg.norm(n))
        corners=[]
        for i,(u,v) in zip(indices,uv):
            t=(float(u)/SIZE,float(v)/SIZE)
            corners.append(f'{i+1}/{tex.setdefault(t,len(tex)+1)}/{len(normals)}')
        polygons.append('f '+' '.join(corners))
    with path.open('w',encoding='ascii',newline='\n') as f:
        f.write('# Excalibur | +Y points toward tip | 1 block per unit | excalibur.png\no Excalibur\n')
        for code,values in [('v',verts),('vt',tex),('vn',normals)]:
            for row in values:
                f.write(code+' '+' '.join('%.9f'%v for v in row)+'\n')
        f.write('s off\n'+'\n'.join(polygons)+'\n')


def verify_obj(path):
    """Read back the game file, independent of the authoring mesh."""
    from mathutils.bvhtree import BVHTree
    data={'v':[], 'vn':[], 'vt':[]}
    triangles=[]
    edges=set()
    for line in path.read_text(encoding='ascii').splitlines():
        tag,*args=line.split()
        if tag in data:
            data[tag].append(tuple(map(float,args)))
        elif tag=='f':
            assert len(args)==3
            corners=[tuple(int(i)-1 for i in a.split('/')) for a in args]
            for corner in corners:
                assert len(corner)==3
                assert all(0<=i<len(data[k]) for i,k in zip(corner,('v','vt','vn')))
            vi,ti,ni=zip(*corners)
            assert len(set(ni))==1
            n=np.array(data['vn'][ni[0]])
            a,b,c=[np.array(data['v'][j]) for j in vi]
            cross=np.cross(b-a,c-a)
            assert np.linalg.norm(cross)>1e-12
            assert np.linalg.norm(n-cross/np.linalg.norm(cross))<1e-7
            assert abs(np.linalg.det(np.diff([data['vt'][j] for j in ti],axis=0)))>1e-12
            for i,j in zip(vi,vi[1:]+vi[:1]):
                assert (i,j) not in edges
                edges.add((i,j))
            triangles.append(vi)
        else:
            assert tag in ('#','s','o')
    vs=data['v']
    assert 400<=len(triangles)<=1500
    assert all((b,a) in edges for a,b in edges)
    assert {a for a,b in edges}==set(range(len(vs)))
    assert set(vs)=={(-x,y,z) for x,y,z in vs}
    assert all(0<=x<=1 for pair in data['vt'] for x in pair)
    a,b,c=np.asarray(vs)[triangles].transpose(1,0,2)
    assert (a*np.cross(b,c)).sum()>0
    tree=BVHTree.FromPolygons(vs,triangles,all_triangles=True)
    assert not any(set(triangles[i]).isdisjoint(triangles[j]) for i,j in tree.overlap(tree))
    assert (0,1.306,0) in vs and abs(np.ptp(vs,axis=0)[1]-1.55)<1e-8
    print('Checked OBJ:',len(triangles),'triangles. XYZ and UV bounds:',
          [(min(axis),max(axis)) for k in ('v','vt') for axis in zip(*data[k])],flush=True)

def material(obj,path):
    mat=bpy.data.materials.new('Excalibur | painted albedo')
    nodes=mat.node_tree.nodes
    nodes.clear()
    tex=nodes.new('ShaderNodeTexImage')
    tex.location=(-410,0)
    tex.image=bpy.data.images.load(str(path))
    tex.image.colorspace_settings.name='sRGB'
    tex.interpolation='Linear'
    tex.extension='EXTEND'
    tex.image.pack()
    tex.image.filepath='//excalibur.png'
    diffuse=nodes.new('ShaderNodeBsdfDiffuse')
    diffuse.location=(-60,0)
    out=nodes.new('ShaderNodeOutputMaterial')
    out.location=(160,0)
    mat.node_tree.links.new(tex.outputs['Color'],diffuse.inputs['Color'])
    mat.node_tree.links.new(diffuse.outputs[0],out.inputs['Surface'])
    nodes.active=tex
    obj.data.materials.append(mat)

def studio():
    scene=bpy.context.scene
    scene.render.engine='CYCLES'
    scene.cycles.device='CPU'
    scene.cycles.samples=12
    scene.cycles.use_denoising=True
    scene.cycles.max_bounces=1
    scene.cycles.diffuse_bounces=1
    scene.render.resolution_x=scene.render.resolution_y=1024
    scene.render.resolution_percentage=100
    scene.render.image_settings.file_format='PNG'
    scene.render.image_settings.color_mode='RGB'
    scene.render.image_settings.color_depth='8'
    scene.render.film_transparent=False
    scene.render.use_file_extension=True
    scene.view_settings.view_transform='Standard'
    scene.view_settings.look='None'
    scene.view_settings.exposure=0
    scene.render.dither_intensity=0
    world=scene.world=bpy.data.worlds.new('Neutral sweep')
    tree=world.node_tree
    back=tree.nodes.get('Background')
    mix=tree.nodes.new('ShaderNodeMixRGB')
    mix.inputs[1].default_value=(.51,.535,.58,1)
    mix.inputs[2].default_value=(.195,.195,.195,1)
    mix.location=(-400,180)
    ray=tree.nodes.new('ShaderNodeLightPath')
    ray.location=(-680,180)
    tree.links.new(ray.outputs['Is Camera Ray'],mix.inputs[0])
    tree.links.new(mix.outputs[0],back.inputs[0])
    tools=bpy.data.collections.new('Preview lights and camera')
    scene.collection.children.link(tools)
    def sun(name,point,energy,color,angle):
        lamp=bpy.data.lights.new(name,'SUN')
        lamp.energy=energy
        lamp.angle=math.radians(angle)
        lamp.color=color
        ob=bpy.data.objects.new(name,lamp)
        tools.objects.link(ob)
        ob.rotation_euler=Vector(point).to_track_quat('Z','Y').to_euler()
    sun('Key',(-.59,.72,1),2.09,(1,.963,.917),14)
    sun('Edge',(.78,.46,-.54),1.85,(.79,.9,1),18)
    cam=bpy.data.cameras.new('Orthographic')
    scene.camera=bpy.data.objects.new('Showcase',cam)
    tools.objects.link(scene.camera)
    cam.type='ORTHO'
    cam.clip_start=.01
    cam.clip_end=100
    tools.hide_select=True
    for ob in tools.objects:
        ob.hide_set(True)
    return scene

def frame(scene,name,center,span,view,roll):
    from mathutils import Matrix, Quaternion
    cam=scene.camera
    n=Vector(view).normalized()
    cam.location=Vector((0,center,0))+n*4
    cam.rotation_mode='QUATERNION'
    right=Vector((0,1,0)).cross(n).normalized()
    axes=Matrix((right,n.cross(right),n)).transposed()
    cam.rotation_quaternion=axes.to_quaternion() @ Quaternion((0,0,1),math.radians(roll))
    cam.data.ortho_scale=span
    scene.render.filepath=str(ROOT/('preview_'+name+'.png'))

def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.context.preferences.filepaths.save_version=0
    bpy.context.preferences.filepaths.file_preview_type='NONE'
    obj=build()
    write_obj(ROOT/'excalibur.obj')
    verify_obj(ROOT/'excalibur.obj')
    tex=ROOT/'excalibur.png'
    write_texture(tex)
    material(obj,tex)
    scene=studio()
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type=='VIEW_3D':
                space=area.spaces.active
                space.shading.type='SOLID'
                space.shading.light='FLAT'
                space.shading.color_type='TEXTURE'
                space.overlay.show_overlays=False
                view=space.region_3d
                view.view_rotation=(1,0,0,0)
                view.view_perspective='ORTHO'
                view.view_location=(0,.531,0)
                view.view_distance=2.5
    shots=[
        ('front',.531,1.70,(0,0,1),0),
        ('angle',.520,1.265,(.76,-.34,1),44),
        ('hilt',.036,.618,(.22,.13,1),0)]
    frame(scene,*shots[0])
    scene.render.filepath='//preview_front.png'
    bpy.ops.wm.save_as_mainfile(filepath=str(ROOT/'excalibur.blend'),relative_remap=False)
    for shot in shots:
        frame(scene,*shot)
        bpy.ops.render.render(write_still=True)

if __name__=='__main__':
    main()

