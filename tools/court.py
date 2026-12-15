"""Generate the original court, ball, animated rig components and court signage."""
from pathlib import Path
from math import *
from PIL import Image, ImageDraw, ImageFont
import json, struct, io, random
import numpy as np
OUT=Path('app/src/main/assets/models')
OUT.mkdir(exist_ok=True, parents=True)
rng=np.random.default_rng(43)
random.seed(43)
bold='/System/Library/Fonts/Supplemental/Arial Black.ttf'
zh='/System/Library/Fonts/STHeiti Medium.ttc'
def label(d,xy,s,size,color,face=bold,anchor='mm'):
    d.text(xy,s,font=ImageFont.truetype(face,size),fill=color,anchor=anchor)
def rgb(s): return tuple(bytes.fromhex(s))
def img(data): return Image.fromarray(np.clip(data,0,255).astype('uint8'))
def normalize(x):return x/np.maximum(np.linalg.norm(x,axis=-1,keepdims=True),1e-9)

class Mesh:
    def __init__(self):
        self.parts={}
    def add(self,color,v,n,tri,uv=None):
        key=color if isinstance(color,str) else id(color)
        tex,pos,norm,idx,coords=self.parts.setdefault(key,(color,[],[],[],[]))
        idx.extend(np.asarray(tri).reshape(-1)+len(pos))
        pos.extend(v);norm.extend(n)
        if uv is not None: coords.extend(uv)
    def quad(self,c,a,b,d,e):
        n=normalize(np.cross(np.subtract(b,a),np.subtract(d,a)))
        self.add(c,[a,b,d,e],[n]*4,[0,1,2,0,2,3],[[0,1],[1,1],[1,0],[0,0]])
    def box(self,c,p,dim):
        x,y,z=np.array(dim)*.5
        a,b,d=p
        for i,j,k in [(0,1,2),(1,2,0),(2,0,1)]:
            for s in (-1,1):
                t=np.diag([x,y,z])
                o=np.asarray(p)+s*t[k]; u=t[i]*s; w=t[j]
                self.quad(c,o-u-w,o+u-w,o+u+w,o-u+w)
    def tube(self,c,a,b,r,sides=10):
        a=np.array(a); b=np.array(b); l=normalize(b-a)
        x=normalize(np.cross(l,[0,1,0] if abs(l[1])<.9 else [1,0,0]))
        y=np.cross(l,x)
        normals=[x*cos(i*tau/sides)+y*sin(i*tau/sides) for i in range(sides)]
        t=[]
        for i in range(sides):
            j=(i+1)%sides
            t.extend([i,j,i+sides,j,j+sides,i+sides])
        self.add(c,[o+v*r for o in [a,b] for v in normals],normals*2,t)
    def ellipsoid(self,c,p,scale,w=20,h=12):
        u,v=np.meshgrid(np.arange(w+1)/w,np.arange(h+1)/h)
        a=u.ravel()*tau-pi; b=pi*(.5-v.ravel())
        n=np.stack((np.cos(b)*np.sin(a),np.sin(b),np.cos(b)*np.cos(a)),axis=1)
        i=(np.arange(h)[:,None]*(w+1)+np.arange(w)[None,:]).ravel()
        j=i+w+1
        self.add(c,n*scale+p,normalize(n/scale),np.stack((i,j,i+1,i+1,j,j+1),1),np.stack((u.ravel(),v.ravel()),1))
    def save(self,name,emit=.62,alpha=1):
        data=bytearray(); views=[]; acc=[]; mats=[]; prim=[]; images=[]; textures=[]
        def add(b):
            views.append(dict(buffer=0,byteOffset=len(data),byteLength=len(b)))
            data.extend(b);data.extend(bytes((-len(data))%4))
            return len(views)-1
        def array(a,fmt='VEC3'):
            scalar=fmt=='SCALAR'
            a=np.asarray(a,dtype='<u4' if scalar else '<f4')
            x=dict(bufferView=add(a.tobytes()),componentType=5125 if scalar else 5126,count=len(a),type=fmt)
            if not scalar:x.update(min=a.min(axis=0).tolist(),max=a.max(axis=0).tolist())
            acc.append(x);return len(acc)-1
        for c,v,n,t,uv in self.parts.values():
            attrs=dict(POSITION=array(v),NORMAL=array(n))
            mat=dict(doubleSided=True)
            pbr=dict(roughnessFactor=.8,metallicFactor=0)
            if isinstance(c,str):
                linear=[(t/255)**2.2 for t in rgb(c)]
                pbr['baseColorFactor']=linear+[alpha]
                if alpha<1:mat.update(alphaMode='BLEND',doubleSided=True)
                mat['emissiveFactor']=[t*emit for t in linear]
            else:
                buf=io.BytesIO()
                c.save(buf,format='PNG')
                ref=dict(index=len(images))
                if c.mode=='RGBA':mat['alphaMode']='BLEND'
                textures.append(dict(source=len(images)))
                images.append(dict(bufferView=add(buf.getvalue()),mimeType='image/png'))
                attrs['TEXCOORD_0']=array(uv,'VEC2')
                pbr['baseColorTexture']=ref
                mat.update(emissiveTexture=ref,emissiveFactor=[emit]*3)
            mat['pbrMetallicRoughness']=pbr
            prim.append(dict(attributes=attrs,indices=array(t,'SCALAR'),material=len(mats)))
            mats.append(mat)
        doc=dict(asset=dict(version='2.0'),scene=0,scenes=[dict(nodes=[0])],nodes=[dict(name=name,mesh=0)],meshes=[dict(primitives=prim)],materials=mats,accessors=acc,buffers=[dict(byteLength=len(data))],bufferViews=views)
        if images:doc.update(images=images,textures=textures)
        j=json.dumps(doc,separators=(',',':')).encode(); j+=b' '*((-len(j))%4)
        (OUT/(name+'.glb')).write_bytes(struct.pack('<4s4I',b'glTF',2,28+len(j)+len(data),len(j),0x4e4f534a)+j+struct.pack('<II',len(data),0x004e4942)+data)

def basketball():
    v,u=np.mgrid[0:768,0:1536].astype('f')
    a=u*tau/1536-pi; b=pi*(.5-v/768)
    x=np.cos(b)*np.sin(a);y=np.sin(b);z=np.cos(b)*np.cos(a)
    # Four channels, two great circles and the sweeping pair of panel seams.
    line=np.minimum.reduce([abs(x),abs(y),abs(abs(z)-.48-.36*x*x)])
    pebble=(np.sin(u*1.32+np.cos(v*.7))+np.cos(v*1.44))*7+rng.normal(0,6,x.shape)
    light=.88+.18*y+.05*np.sin(a*4)
    panel=np.array([241,106,33])*light[:,:,None]+pebble[:,:,None]
    panel[line<.027]*=.68
    panel[line<.018]=[34,24,26]
    tex=img(panel)
    m=Mesh();m.ellipsoid(tex,[0,0,0],[1,1,1],96,64);m.save('basketball',.83)
    k,j=np.mgrid[-1:1:512j,-1:1:512j]
    shadow=img(np.stack((j*0+24,j*0+14,j*0+10,205*np.maximum(0,1-k*k-j*j)**2),2))
    m=Mesh();m.quad(shadow,(-1,0,1),(1,0,1),(1,0,-1),(-1,0,-1));m.save('shadow')
    icon=Image.new('RGB',(512,512),'#0a2335');d=ImageDraw.Draw(icon)
    d.ellipse((54,54,458,458),fill='#f86d24')
    d.line((54,256,458,256),fill='#151f27',width=16);d.line((256,54,256,458),fill='#151f27',width=16)
    for cx in (-7,519): d.ellipse((cx-158,59,cx+158,453),outline='#151f27',width=15)
    for path in ['mipmap-xxxhdpi/ic_spatial_launcher.png','drawable/ic_launcher_foreground.png']:
        icon.save(Path('app/src/main/res')/path)
def floor():
    w=2048
    k,j=np.mgrid[:w,:w].astype('f')
    x=(j/w-.5)*18; z=(k/w-.5)*18
    grain=4*np.sin(x*172+np.sin(z*3+x*2))+rng.normal(0,2,x.shape)
    for i in range(0,w,15):
        cut=random.randrange(220)
        for q in range(cut-240,w,240):
            grain[max(0,q):q+240,i:i+15]+=random.randrange(-13,12)
            if q>=0:grain[q,i:i+15]-=30
        grain[:,i]-=32
    wood=np.array([216,157,93])+grain[:,:,None]
    paint=(abs(x)>7.5)|(abs(z)>7.6)|((abs(x)<2.45)&(z< -2.1))
    wood[paint]=np.array([32,94,111])+grain[paint,None]*.55
    lane=(abs(x)<2.35)&(z< -2.14)&(z> -7.55)
    wood[lane]=np.array([37,108,122])+grain[lane,None]*.6
    # Court lines, concentric arcs and the baseline.
    dist=np.hypot(x,z+6)
    mark=(abs(abs(x)-7.5)<.033)|(abs(abs(z)-7.6)<.033)|(abs(dist-6.72)<.033)|((abs(abs(x)-2.45)<.03)&(z< -2.1))|((abs(x)<2.45)&(abs(z+2.1)<.033))|(abs(np.hypot(x,z+2.1)-1.8)<.032)|((z> -6)&(abs(dist-1.25)<.033))
    wood[mark]=[248,235,204]
    wood[(abs(dist-6.83)<.045) | ((abs(abs(x)-7.68)<.06))]=[236,81,29]
    lighting=.62+.37*np.exp(-.026*(x*x+z*z))+.1*np.cos(2*x+z*.25)**6
    for dx in [-4,-2,2,4]:
        lighting+=.21*np.exp(-2*(x-dx)**2)*np.exp(-.1*(z+3)**2)
    return img(wood*lighting[:,:,None])

if __name__=='__main__':basketball()

def gym():
    m=Mesh()
    m.quad(floor(),(-9,0,9),(9,0,9),(9,0,-9),(-9,0,-9))
    deep='122033'; frame='263a4e'; white='faf2d9'; orange='ff592a'; teal='148990'
    wall=Image.new('RGB',(2048,1024),'#112234'); d=ImageDraw.Draw(wall)
    for i in range(0,2048,16):
        d.rectangle((i,0,i+13,1024),fill=random.choice(['#253e53','#22384d','#20364a']))
        d.rectangle((i,625,i+13,820),fill=random.choice(['#ae6841','#be8151','#9c603a']))
    d.rectangle((0,822,2048,1024),fill='#12243a')
    for i in range(0,2048,90):
        d.line((i,825,i,1024),fill='#40546a',width=3)
    for i in range(0,2048,256):
        for j in range(3):
            for k in range(3):
                x=i+12+78*k; y=183+j*78
                d.rectangle((x,y,x+72,y+71),fill=['#90bed5','#b0dded','#ebf6fa'][j])
    for y in (153,440,611,820):d.line((0,y,2048,y),fill='#0e2538',width=10)
    for y in (608,815):d.line((0,y,2048,y),fill='#ffa953',width=4)
    for s in [-1,1]:
        z=-9*s
        m.quad(wall,(-9*s,0,z),(9*s,0,z),(9*s,9,z),(-9*s,9,z))
        m.quad(wall,(-9*s,0,9*s),(-9*s,0,-9*s),(-9*s,9,-9*s),(-9*s,9,9*s))
        for k in range(-8,9,2):
            m.box(frame,(8.92*s,4.5,k),(.15,9,.12))
            m.box(frame,(k,4.5,z+.06*s),(.12,9,.12))
        # Tiered benches, aisles, railing and padded risers.
        for i in range(6):
            x=(6.7+i*.37)*s
            m.box(frame,(x,.16+i*.29,0),(.39,.325,17.5))
            m.box('b97146',(x,.33+i*.29,0),(.42,.055,17.5))
            for j in range(-16,17):
                if j%9==0:continue
                m.box(teal if (i+j)%5 else 'e56637',(x,.51+i*.29,j*.51),(.09,.32,.46))
        for x in (-5.75,5.75):
            for i in range(4):
                m.box(deep,(x,.22+i*.35,(-7.18-i*.47)*s),(3.9,.45,.49))
                m.box('95573c',(x,.45+i*.35,(-7.18-i*.47)*s),(3.9,.055,.49))
                for j in range(-3,4):
                    m.box('167183' if j%3 else 'cf572f',(x+j*.54,.62+i*.35,(-7.3-i*.47)*s),(.49,.35,.13))
        # Basketball stanchion, regulation height rim and woven net.
        m.box(deep,(0,1.20,-8.15*s),(.71,2.4,.71))
        m.box('156578',(0,1.14,-7.77*s),(.64,2.24,.08))
        for x in (-.2,.2):
            m.tube(frame,(x,2,-8.1*s),(x,3.47,-6.36*s),.085)
            m.tube(frame,(x,3.47,-6.36*s),(x,2.93,-8.1*s),.052)
        z=-6.35*s
        m.box('b3cfce',(0,3.44,z),(1.83,1.12,.05))
        for w,h,y,c in [(1.83,1.12,3.44,deep),(.62,.46,3.32,'ba3b25')]:
            for q in (-1,1):
                m.box(c,(q*w*.5,y,z+.04*s),(.037,h,.033))
                m.box(c,(0,y+q*h*.5,z+.04*s),(w,.037,.033))
        m.box(orange,(0,3.05,z+.07*s),(.19,.07,.14))
        def rim(i,h=0,r=.235):return (r*cos(tau*i/36),3.05-h,s*(-5.99+r*sin(tau*i/36)))
        for i in range(36):m.tube(orange,rim(i),rim(i+1),.017)
        if s==1: continue  # Near basket uses simulated cords.
        for i in range(0,36,3):
            for q in (-1,1):
                for k in range(4):
                    m.tube(white,rim(i+q*k,k*.11,.225-.022*k),rim(i+q*(k+1),(k+1)*.11,.203-.022*k),.0045,5)
    m.box(deep,(0,9,0),(18,.10,18))
    for z in range(-8,9,2):
        for y in [7.45,8.6]:m.box(frame,(0,y,z),(18,.14,.16))
        for i in range(-9,9):
            m.tube(frame,(i,7.45 if i%2 else 8.6,z),(i+1,8.6 if i%2 else 7.45,z),.055)
        for x in [-5,0,5]:
            m.box(white,(x,7.34,z),(2.8,.07,.36))
    m.save('court',.74)
    m=Mesh()
    m.tube(white,(0,0,0),(0,1,0),.005,6)
    m.save('netCord',.9)

def glove(gripping=False,loose=False):
    m=Mesh()
    # Palm facing down, wrist extends toward the sideline.
    skin='c37c53'; tip='da9568'
    m.ellipsoid(skin,[.016,.027,0],[.064,.028,.053])
    m.ellipsoid('ad6645',[.067,.037,0],[.051,.031,.043])
    for i in range(4):
        z=(i-1.5)*.025
        a=(-.018,.028,z)
        for k,extent in enumerate([.047,.034,.024]):
            b=(a[0]-extent*[.94,1,.96,.79][i],a[1]-.004-k*.005,a[2]+z*.155)
            if gripping:
                angle=[.34,.79,1.19][k]
                b=(a[0]-extent*cos(angle),a[1]-extent*sin(angle),a[2]+z*.22)
            radius=.012-k*.0015
            m.tube(skin,a,b,radius)
            m.ellipsoid(skin if k<2 else tip,b,[radius*1.13,radius,radius])
            a=b
    m.tube(skin,(.04,.027,.031),(.002,.024,.075),.016)
    thumb=(.028,.058,.119) if loose else (-.036,.015,.092)
    m.tube(skin,(.002,.024,.075),thumb,.014)
    m.ellipsoid(tip,thumb,[.015,.014,.014])
    m.tube('1e3042',(.071,.039,0),(.124,.048,0),.048)
    m.tube('f57135',(.078,.040,0),(.087,.042,0),.049)
    m.tube('f3dfb8',(.095,.043,0),(.1,.044,0),.049)
    if not gripping: m.save('hand',.68)
    for side in [-1,1]:
        palm=Mesh()
        for c,v,n,t,uv in m.parts.values():
            def orient(a):return np.array([[-side*z,y,x] for x,y,z in a])
            indices=np.array(t).reshape(-1,3)
            if side<0:indices=indices[:,::-1]
            palm.add('2ddacd' if side<0 and c=='f57135' else c,orient(v),orient(n),indices)
        if gripping:
            if not loose:palm.save('grip' if side>0 else 'gripLeft',.86)
            elif side<0:palm.save('looseLeft',.86)
        else:palm.save('left' if side<0 else 'right',.86)
    if gripping:return
    legs()
    legs(True)
    m=Mesh()
    for i in range(20):
        a=i/20; b=(i+1)/20
        m.tube('243950' if i not in [2,3] else '324c61',(0,a,0),(0,b,0),.044+.024*a)
    m.save('sleeve',.65)

def legs(preview=False):
    stance=Mesh()
    upper=Mesh() if preview else stance
    for side in [-1,1]:
        x,z=.26*side,.29*side
        accent='ff7436' if side>0 else '24c6bc'
        stance.ellipsoid('121d2b',(x,.018,z-.057),(.083,.024,.167))
        stance.ellipsoid('ebecdf',(x,.036,z-.057),(.078,.031,.163))
        stance.ellipsoid('253852',(x,.07,z-.055),(.077,.062,.151))
        stance.ellipsoid(accent,(x,.073,z-.151),(.060,.04,.052))
        for i in range(5):
            stance.tube('f7edd4',(x-.039,.121-i*.003,z-.034-i*.019),(x+.039,.121-i*.003,z-.034-i*.019),.005)
        stance.tube('e9eeea',(x,.087,z),(x,.24,z),.055)
        stance.tube(accent,(x,.19,z),(x,.212,z),.056)
        stance.tube('23364c',(x,.23,z),(x,.598,z),.071)
        stance.ellipsoid('213146',(x,.565,z),(.083,.094,.09))
        a=np.array([x,.57,z]); b=np.array([side*.16,.87,.62])
        upper.tube('18283e',a,b,.095,22)
        if preview:
            # A cutaway between the knee and hip keeps the far-side catch visible.
            rim=normalize(np.cross(b-a,np.array([0,1.67,.25])-a))
            for edge in (-1,1):
                offset=edge*.086*rim
                stance.tube('18283e',a+offset,b+offset,.008,8)
            stance.tube('18283e',a,a+.20*(b-a),.095,22)
            stance.tube('18283e',a+.78*(b-a),b,.095,22)
        stance.tube(accent,a+.10*(b-a),a+.14*(b-a),.097,22)
        stance.tube('efe6cb',a+.16*(b-a),a+.18*(b-a),.097,22)
    if preview:
        stance.save('gateLower',.79)
        upper.save('gateUpper',.79,.34)
    else:stance.save('stance',.79)

def shot_assets():
    dot=Mesh()
    dot.ellipsoid('38e3d2',(0,0,0),(.022,.022,.022),10,7)
    dot.save('arcDot',1.0)
    for name,color,r in [('predicted','37eed6',.24),('actual','ff882b',.16)]:
        m=Mesh()
        def pt(i):return (r*cos(tau*i/32),0,r*sin(tau*i/32))
        for i in range(32):m.tube(color,pt(i),pt(i+1),.017,6)
        m.save(name,1)
    for name,rows in [('shotScore',[('出手速度','m/s'),('出手转速','rpm')]),('shotRange',[('预计距离','m'),('实际距离','m')])]:
        card=Image.new('RGB',(768,248),'#102238')
        d=ImageDraw.Draw(card)
        for i,(caption,unit) in enumerate(rows):
            color=['#44ebd6','#ff9951'][i] if name=='shotRange' else '#deedf2'
            label(d,(39,62+124*i),caption,67,color,zh,'lm')
            label(d,(689,62+124*i),unit,48,'#ffa268',zh)
        m=Mesh();m.quad(card,(-.5,-.161,0),(.5,-.161,0),(.5,.161,0),(-.5,.161,0));m.save(name,.9)

def boards():
    shot_assets()
    card=Image.new('RGB',(768,628),'#102238')
    d=ImageDraw.Draw(card)
    for i,(caption,unit) in enumerate([('拍球高度','cm'),('落地冲量','N·s'),('回弹偏角','°'),('触地压缩','%')]):
        y=78+157*i
        label(d,(44,y),caption,61,'#deedf2',zh,'lm')
        label(d,(672,y),unit,44,'#ffa268',anchor='lm')
        if i<3: d.line((44,y+78,724,y+78),fill='#28455b',width=4)
    m=Mesh();m.quad(card,(-.5,-.41,0),(.5,-.41,0),(.5,.41,0),(-.5,.41,0));m.save('stats',.9)
    for i,s in enumerate("0123456789.-"):
        card=Image.new('RGB',(70,108),'#102238')
        label(ImageDraw.Draw(card),(35,54),s,82,'#ffffff')
        m=Mesh();m.quad(card,(-.5,-.77,0),(.5,-.77,0),(.5,.77,0),(-.5,.77,0));m.save('glyph'+str(i),.9)

    card=Image.new('RGB',(768,248),'#102238')
    d=ImageDraw.Draw(card)
    for i,txt in enumerate(['体前换手','胯下换手']):
        label(d,(39,62+124*i),txt,69,'#deedf2',zh,'lm')
        label(d,(694,62+124*i),'次',58,'#ffa268',zh)
    m=Mesh();m.quad(card,(-.5,-.161,0),(.5,-.161,0),(.5,.161,0),(-.5,.161,0));m.save('score',.9)
    card=Image.new('RGB',(768,248),'#102238')
    d=ImageDraw.Draw(card)
    for i,txt in enumerate(['成功拍球','预测补拍']):
        label(d,(39,62+124*i),txt,69,'#deedf2',zh,'lm')
        label(d,(694,62+124*i),'次',58,'#ffa268',zh)
    m=Mesh();m.quad(card,(-.5,-.161,0),(.5,-.161,0),(.5,.161,0),(-.5,.161,0));m.save('replayScore',.9)
    card=Image.new('RGB',(1024,660),'#102238')
    d=ImageDraw.Draw(card)
    for y in [216,338,460,582]:
        d.line((36,y,988,y),fill='#294559',width=3)
    d.line((36,582,988,582),fill='#de975e',width=6)
    label(d,(50,74),'球路监视    /    模拟丢帧',57,'#d5eaf2',zh,'lm')
    for x,c,txt in [(127,'#30d5c4','L'),(897,'#ff945a','R')]:
        label(d,(x,370),txt,72,c)
    m=Mesh();m.quad(card,(-.5,-.322,0),(.5,-.322,0),(.5,.322,0),(-.5,.322,0));m.save('monitor',.9)
    d.rectangle((0,0,1023,150),fill='#102238')
    label(d,(50,74),'球路监视    /    模拟遮挡',57,'#d5eaf2',zh,'lm')
    m=Mesh();m.quad(card,(-.5,-.322,0),(.5,-.322,0),(.5,.322,0),(-.5,.322,0));m.save('blindMonitor',.9)
    card=Image.new('RGB',(768,248),'#102238')
    d=ImageDraw.Draw(card)
    for i,txt in enumerate(['拍球次数','实时转速']):
        label(d,(39,62+124*i),txt,67,'#deedf2',zh,'lm')
        label(d,(687,62+124*i),['次','rpm'][i],49,'#ffa268',zh)
    m=Mesh();m.quad(card,(-.5,-.161,0),(.5,-.161,0),(.5,.161,0),(-.5,.161,0));m.save('spinScore',.9)
    card=Image.new('RGB',(768,248),'#102238')
    d=ImageDraw.Draw(card)
    for i,txt in enumerate(['下拍初速','触球转速']):
        label(d,(39,62+124*i),txt,67,'#deedf2',zh,'lm')
        label(d,(689,62+124*i),['m/s','rpm'][i],48,'#ffa268',zh)
    m=Mesh();m.quad(card,(-.5,-.161,0),(.5,-.161,0),(.5,.161,0),(-.5,.161,0));m.save('powerScore',.9)
    for i,(title,en) in enumerate([('低位控球','LOW'),('高位运球','HIGH'),('斜向运球','ANGLE'),('触地慢放','0.2x'),('双手练习','LIVE'),('左右换手','CROSS'),('胯下运球','LEGS'),('胯下慢放','0.2x'),('平视测试','REPLAY'),('预测补拍','ASSIST'),('学习节奏','TRACK'),('双手遮挡','HIDDEN'),('恢复追踪','RESUME'),('停止补拍','LIMIT'),('节奏补拍','RHYTHM'),('减速停球','SLOW'),('已暂停','PAUSED'),('弯腰捡球','REACH'),('抓稳篮球','GRIP'),('起身持球','LIFT'),('松手落球','DROP'),('重新运球','DRIBBLE'),('右手护球','RIGHT'),('双手抱球','HOLD'),('向前持球','EXTEND'),('上举持球','HIGH'),('左手护球','LEFT'),('急停收球','STOP'),('翻掌缓冲','CUSHION'),('脱手落球','SLIP'),('正向转腕','TWIST +'),('反向转腕','TWIST -'),('正拍','CENTER'),('轻拍','08 CM   ·   0.67x'),('中拍','24 CM   ·   0.67x'),('重拍','40 CM   ·   0.67x'),('轻重交替','RHYTHM'),('轻拍','LIGHT   /   1x'),('重拍','HEAVY   /   1x'),('轻拍','LIGHT   /   0.5x'),('重拍','HEAVY   /   0.5x'),('换手变力','CROSSOVER'),('右手轻拍','R   /   LIGHT    1x'),('右手重拍','R   /   HEAVY   1x'),('左手轻拍','L   /   LIGHT    1x'),('左手重拍','L   /   HEAVY   1x'),('右手轻拍','R   /   LIGHT   0.5x'),('右手重拍','R   /   HEAVY   0.5x'),('左手轻拍','L   /   LIGHT   0.5x'),('左手重拍','L   /   HEAVY   0.5x'),('胯下变力','LEGS'),('轻投','01   /   SHORT'),('向左投','02   /   LEFT'),('向右投','03   /   RIGHT'),('强力投','04   /   LONG'),('正面投','05   /   CENTER'),('投篮命中','SCORE'),('已落地','LANDED'),('投篮出手','SHOT'),('篮网慢放','NET   /   0.25x'),('碰筐弹出','RIM   /   0.25x'),('板筐连碰','BANK + RIM'),('打板命中','BANK   /   0.25x')]):
        card=Image.new('RGB',(768,248),'#102238');d=ImageDraw.Draw(card)
        light=i in (37,39,42,44,46,48)
        accent='#35d9bf' if light else '#ff6929'
        d.rectangle((0,0,16,248),fill=accent)
        label(d,(56,52),('0'+str(i+1)+'   /   ' if i<4 else '')+en,41,accent if light else '#ff9261',anchor='lm')
        label(d,(50,151),title,95,'#fafafa',zh,'lm')
        for k in range(4): d.polygon([(561+k*42,64),(592+k*42,64),(564+k*42,176),(533+k*42,176)],fill=accent if light and k==0 else '#eb6737' if not light and k<=i else '#28455b')
        m=Mesh();m.quad(card,(-.5,-.161,0),(.5,-.161,0),(.5,.161,0),(-.5,.161,0));m.save('phase'+str(i),.9)
    for i,s in enumerate(['进入练习','观看示范','重新发球','允许手部追踪','单手示范','双手示范','平视测试','遮挡测试','捡球测试','急停测试','脱手测试','力度测试','轻重交替','换手变力','胯下变力','投篮测试']):
        card=Image.new('RGB',(512,144),'#0d2336');d=ImageDraw.Draw(card)
        d.rectangle((0,132,511,143),fill='#f3773b')
        label(d,(256,65),s,64,'#ffffff',zh)
        m=Mesh();m.box('102338',(0,0,-.012),(1,.28,.02))
        m.quad(card,(-.5,-.14,0),(.5,-.14,0),(.5,.14,0),(-.5,.14,0));m.save('mode'+str(i),.94)

if __name__=='__main__':gym();glove();glove(True);glove(True,True);boards()
