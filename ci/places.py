import subprocess,time,re,json,sys,os
P='com.myagkov.whenthen'
os.makedirs('shots',exist_ok=True); n=0
def sh(c,t=60):
    r=subprocess.run(['adb','shell',c],capture_output=True,text=True,timeout=t); return r.stdout+r.stderr
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True,timeout=180)
def shot(name):
    global n; n+=1
    open(f'shots/{n:02d}-{name}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
def nodes():
    for _ in range(4):
        sh('uiautomator dump /sdcard/u.xml'); x=sh('cat /sdcard/u.xml')
        if '<node' in x: return re.findall(r'<node[^>]*?text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
        time.sleep(2)
    return []
API=int(subprocess.run(['adb','shell','getprop','ro.build.version.sdk'],capture_output=True,text=True).stdout or 35)
def tap(text,exact=True,scroll=True):
    for i in range(6):
        for t,d,a,b,c,e in nodes():
            if (text in (t,d)) if exact else (text in t or text in d):
                sh(f'input tap {(int(a)+int(c))//2} {(int(b)+int(e))//2}'); time.sleep(2); print('tap',text); return True
        if not scroll: break
        sh('input swipe 500 1500 500 900 300'); time.sleep(1)
    print('NOT FOUND',text); shot('missing'); return False
def geo(lat,lon): adb('emu','geo','fix',str(lon),str(lat))

def fence(): return sorted(set(re.findall(r'(?:id=|Id[=: ]+|\[)(p?\d+)[,\] ]',sh('dumpsys activity service com.google.android.gms/.geofencer 2>/dev/null | grep -i whenthen | head -20'))))
def pref(k):
    x=sh(f'cat {f}').replace('&quot;','"').replace('&amp;','&'); return re.findall(f'name="{k}">([^<]*)',x)
def typ(label,text):
    tap(label,scroll=False); sh(f'input text {text}'); time.sleep(1); sh('input keyevent 111'); time.sleep(1)
adb('root'); time.sleep(5); adb('wait-for-device')
print('INSTALL',adb('install','-r','-g','app.apk').stdout.strip())
for p in ['ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','ACCESS_BACKGROUND_LOCATION','POST_NOTIFICATIONS','BLUETOOTH_CONNECT']: sh(f'pm grant {P} android.permission.{p}')
sh('settings put secure location_mode 3'); geo(50.4501,30.5234)
sh(f'am start -n {P}/.MainActivity'); time.sleep(6); sh(f'am force-stop {P}')
base=dict(enabled=True,title='T',text='Hello {місце}',sound=True,repeat=False,cooldown=True,window=False,to=660,days=[1,2,3,4,5,6,7],source='PLACE',address='map',networks=[],devices=[],once=False,appPackage='',appLabel='',autoOpen=False); base['from']=360
H=dict(deviceName='Дім',lat=50.4501,lon=30.5234,radius=150); D=dict(deviceName='Дача',lat=50.6,lon=30.9,radius=1000)
rules=[dict(base,id=1,name='R1',trigger='CONNECT',**H),dict(base,id=2,name='R2',trigger='DISCONNECT',**H),dict(base,id=3,name='R3',trigger='CONNECT',**D),dict(base,id=4,name='BT',trigger='CONNECT',**dict(H,deviceName='Mazda'))]
rules[3].update(source='BLUETOOTH',address='00:11',lat=0.0,lon=0.0,devices=[dict(a='00:11',n='Mazda')])
esc=lambda s:s.replace('&','&amp;').replace('"','&quot;')
x=f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"rules\">{esc(json.dumps(rules,ensure_ascii=False))}</string><int name=\"nextId\" value=\"5\" /><string name=\"cars\">[{{&quot;address&quot;:&quot;00:11&quot;,&quot;name&quot;:&quot;Mazda&quot;}}]</string><string name=\"fences\">[&quot;1|50.4501|30.5234|150&quot;]</string></map>"
open('p.xml','w').write(x); f=f'/data/data/{P}/shared_prefs/whenthen.xml'
adb('push','p.xml','/data/local/tmp/p.xml'); own=sh(f'stat -c %u:%g /data/data/{P}').strip()
sh(f'mkdir -p /data/data/{P}/shared_prefs; cp /data/local/tmp/p.xml {f}; chown -R {own} /data/data/{P}/shared_prefs; chmod 660 {f}; restorecon -R /data/data/{P}'); adb('logcat','-c')
sh(f'am start -n {P}/.MainActivity'); time.sleep(8); shot('home')
print('MIG places',pref('places')); print('MIG rules',[ (r['name'],r['places']) for r in json.loads(pref('rules')[0])]); print('MIG fences',pref('fences'))
def texts(): return [t for t,*_ in nodes() if t]
def walk(l):
    sh(f'am start -n {P}/.MainActivity'); time.sleep(4); shot(l+'-home'); t=texts(); print('LANG',l,t[:6])
    x=[n for n in nodes() if n[0]=='R3']
    if x: a=x[0]; sh(f'input tap {(int(a[2])+int(a[4]))//2} {(int(a[3])+int(a[5]))//2}'); time.sleep(2); shot(l+'-edit'); sh('input swipe 500 1700 500 500 400'); time.sleep(1); shot(l+'-edit2'); sh('input keyevent 4'); time.sleep(1)
def settings():
    sh(f'input tap {W-90} {G}'); time.sleep(3)
W=int(re.findall(r'(\d+)x',sh('wm size'))[-1]); G=0
for t,d,a,b,c,e in nodes():
    if d in ('Settings','Налаштування'): G=(int(b)+int(e))//2; W=(int(a)+int(c))//2+90
print('GEAR',W,G,texts()[:4])
if API>=33:
    for l in ['en','uk','cs','de','es','fr','it','pl','pt','ro','tr','ar']:
        sh(f'cmd locale set-app-locales {P} --user 0 --locales {l}'); time.sleep(3); walk(l)
        if l in ('de','uk','fr','tr'): settings(); shot(l+'-settings'); sh('input keyevent 4'); time.sleep(1)
    sh(f'cmd locale set-app-locales {P} --user 0 --locales ""'); time.sleep(3)
else: walk('default')
# вибір у застосунку
settings()
def pick(first,lang):
    for i in range(8):
        if any(first==t for t in texts()): break
        sh('input swipe 500 1500 500 900 300'); time.sleep(1)
    tap(first,scroll=False); shot('picker'); tap(lang,scroll=False); time.sleep(4); shot('picked-'+lang); print('PICK',lang,texts()[:5])
pick('Same as phone','Deutsch'); print('PREF',pref('language'),sh(f'cmd locale get-app-locales {P}')[:120] if API>=33 else '')
sh(f'am force-stop {P}'); sh(f'am start -n {P}/.MainActivity'); time.sleep(5); print('RESTART',texts()[:3]); settings(); pick('Deutsch','Wie auf dem Telefon'); 
def system(tag):
    sh(f'setprop persist.sys.locale {tag}; settings put system system_locales {tag}; stop; sleep 3; start'); time.sleep(15)
    for i in range(40):
        if sh('getprop sys.boot_completed').strip()=='1' and 'mCurrentFocus' in sh('dumpsys window'): break
        time.sleep(3)
    time.sleep(25); sh('input keyevent 82'); sh(f'am start -n {P}/.MainActivity'); time.sleep(8); print('SYSTEM',tag,sh('getprop persist.sys.locale').strip(),texts()[:4]); shot('system-'+tag)
for t in ('ja-JP','uk-UA','pt-PT'): system(t)
print('CRASH',sh('logcat -d -b crash')[-4000:])
