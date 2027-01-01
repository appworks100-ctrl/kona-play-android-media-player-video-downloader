# Builds index.html from template.html and the app's own Kotlin files, so the preview draws what the app draws.
import re,json,os
h=os.path.dirname(os.path.abspath(__file__)); k=os.path.join(h,'../../app/src/main/java/com/kona/mediadownloader/ConeNebulaV2')
s=open(k+'Shaders.kt',encoding='utf-8').read(); d=open(k+'Director.kt',encoding='utf-8').read()
S=dict(re.findall(r'const val (\w+) = """(.*?)"""',s,re.S))
DEF={a:float(b) for a,b in re.findall(r'(\w+)\((-?[\d.]+)f\)',re.search(r'enum class K.*?\{(.*?)\n    \}',d,re.S)[1])}
PH=[]
for m in re.finditer(r'Phase\("(\w+)", "[^"]+", ([\d.]+)f, ([\d.]+)f, ([\d.]+)f, (\w+),(.*?)\),\n',d,re.S):
    PH.append(dict(id=m[1],w=float(m[2]),hold=[float(m[3]),float(m[4])],hot=m[5]=='true',p={**DEF,**{a:float(b) for a,b in re.findall(r'K\.(\w+) to (-?[\d.]+)f',m[6])}}))
W=[[a,float(b),c=='true'] for a,b,c in re.findall(r'Wander\(K\.(\w+), ([\d.]+)f, (\w+)\)',d)]
assert len(PH)==9 and len(W)==11 and len(DEF)>50,(len(PH),len(W),len(DEF))
t=open(h+'/template.html',encoding='utf-8').read()
j=lambda x:json.dumps(x,ensure_ascii=False).replace('</','<\\/')
sh='{\n'+',\n'.join(n+':String.raw`'+b+'`' for n,b in S.items())+'\n}'
assert '`' not in ''.join(S.values()) and '\\' not in ''.join(S.values())
for a,b in (('SHADERS',sh),('DEFAULTS',j(DEF)),('PHASES','[\n'+',\n'.join(map(j,PH))+'\n]'),('WANDER',j(W))): t=t.replace(f'/*{a}*/',b)
open(h+'/index.html','w',encoding='utf-8',newline='\n').write(t)
