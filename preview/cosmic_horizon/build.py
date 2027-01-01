# Builds index.html from template.html and the app's own shaders and strings, so the preview draws what the app draws.
import re,json,os,glob
h=os.path.dirname(os.path.abspath(__file__)); k=h+'/../../app/src/main/'
S={}
for f,names in (('ConeNebulaV2Shaders',('PRE','FULL_V','HIGH_F','BLUR_F')),('CosmicHorizonShaders',('COMMON','BACK_F','STREAK_V','STREAK_F','COMBINE_F','FINAL_F'))):
    d=dict(re.findall(r'const val (\w+) = """(.*?)"""',open(k+'java/com/kona/mediadownloader/'+f+'.kt',encoding='utf-8').read(),re.S))
    S.update({n:d[n] for n in names})
assert '`' not in ''.join(S.values()) and '\\' not in ''.join(S.values())
ar={}
for f in glob.glob(k+'res/values-ar/*.xml'): ar.update(re.findall(r'<string name="(\w+)">(.*?)</string>',open(f,encoding='utf-8').read()))
L=[[a,ar[b],c] for a,b,c in (('audioGain','vp_reactivity',0),('sway','vp_sway',0),('approach','vp_approach',0),('rush','vp_rush',0),('glow','vp_horizon_glow',0),('dust','vp_stars_dust',0),('exposure','vp_brightness',.3))]
t=open(h+'/template.html',encoding='utf-8').read()
t=t.replace('/*SHADERS*/','{\n'+',\n'.join(n+':String.raw`'+b+'`' for n,b in S.items())+'\n}').replace('/*LABELS*/',json.dumps(L,ensure_ascii=False))
open(h+'/index.html','w',encoding='utf-8',newline='\n').write(t)
