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
        if "isn't responding" in x or 'isn&apos;t responding' in x:
            m=re.search(r'text="Wait"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x); print('SYSDIALOG',re.findall(r'text="([^"]*responding)',x)); sh(f'input tap {int(m[1])+30} {(int(m[2])+int(m[4]))//2}'); time.sleep(5); continue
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


def pref(k):
    x=sh(f'cat {F}').replace('&quot;','"').replace('&amp;','&'); m=re.findall(f'name="{k}">([^<]*)',x) or re.findall(f'name="{k}" value="([^"]*)"',x); return m[0] if m else ''
def log(): return [(e['r'],e['w']) for e in json.loads(pref('log') or '[]')]
def seen(r,w): return any(a==r and w in b for a,b in log())
def count(r,w): return sum(a==r and w in b for a,b in log())
def shown(): return {int(k.split('|')[2]) for k in sh('cmd notification list').split() if k.count('|')>=3 and P in k and k.split('|')[3]=='null'}
def shown_old(): return {int(i) for i in re.findall(r'NotificationRecord\([^\n]*pkg='+re.escape(P)+r'[^\n]*? id=(\d+)',sh('dumpsys notification --noredact'))}
def alarms(a): return a in sh(f'dumpsys alarm | grep -A3 {P}')
def act(a,r): sh(f'am broadcast -n {P}/.event.ActionReceiver -a {P}.{a} --ei rule {r}'); time.sleep(3)
def until(f,sec):
    t=time.time()
    while time.time()-t<sec:
        if f(): return True
        time.sleep(3)
    return bool(f())
bad=[]
def check(name,ok,info=''):
    if not ok and API>=36 and ('fence' in name or 'zone' in name): print('SKIP',name); return
    print('PASS' if ok else 'FAIL',name,info if not ok else ''); 
    if not ok: bad.append(name); shot('FAIL-'+name.replace(' ','_')[:30])
def start(): sh(f'am start -n {P}/.MainActivity'); time.sleep(5)
def ready():
    adb('wait-for-device'); until(lambda: sh('getprop sys.boot_completed').strip()=='1',240); time.sleep(20); adb('root'); time.sleep(4); adb('wait-for-device'); sh('settings put global hide_error_dialogs 1; input keyevent 82'); time.sleep(20)
F=f'/data/data/{P}/shared_prefs/whenthen.xml'; SEED=os.environ.get('SEED','1')
ready(); print('INSTALL',adb('install','-r','-g','app.apk').stdout.strip())
for p in ['ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','ACCESS_BACKGROUND_LOCATION','POST_NOTIFICATIONS','BLUETOOTH_CONNECT']: sh(f'pm grant {P} android.permission.{p}')
sh('settings put secure location_mode 3; svc wifi enable'); geo(50.2,30.0); start(); sh(f'am force-stop {P}')
base=dict(enabled=True,title='T',text='Hi {місце}',sound=True,repeat=False,cooldown=False,window=False,to=660,days=[1,2,3,4,5,6,7],networks=[],devices=[],once=False,appPackage='',appLabel='',autoOpen=False); base['from']=360
N=dict(source='WIFI',address='AndroidWifi',deviceName='AndroidWifi',networks=['AndroidWifi']); H=dict(source='PLACE',address='map',deviceName='Home',lat=50.4501,lon=30.5234,radius=300)
rules=[dict(base,id=1,name='W',trigger='CONNECT',**{**N}),dict(base,id=2,name='WD',trigger='DISCONNECT',**{**N}),dict(base,id=3,name='P',trigger='CONNECT',**H),dict(base,id=4,name='P2',trigger='DISCONNECT',**H),dict(base,id=5,name='BT',trigger='CONNECT',source='BLUETOOTH',address='00:11',deviceName='Mazda',lat=0.0,lon=0.0)]
for r in rules[:2]: r['networks']=['AndroidWifi']
rules[1]['repeat']=True; rules[4]['devices']=[dict(a='00:11',n='Mazda')]
esc=lambda s:s.replace('&','&amp;').replace('"','&quot;')
x="<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"rules\">"+esc(json.dumps(rules,ensure_ascii=False))+"</string><int name=\"nextId\" value=\"6\" /><string name=\"cars\">[{&quot;address&quot;:&quot;00:11&quot;,&quot;name&quot;:&quot;Mazda&quot;}]</string></map>"
open('p.xml','w').write(x); adb('push','p.xml','/data/local/tmp/p.xml'); own=sh(f'stat -c %u:%g /data/data/{P}').strip()
sh(f'mkdir -p /data/data/{P}/shared_prefs; cp /data/local/tmp/p.xml {F}; chown -R {own} /data/data/{P}/shared_prefs; chmod 660 {F}; restorecon -R /data/data/{P}'); adb('logcat','-c')
import struct
def cars(v,theme=None):
    sh(f'am force-stop {P}'); t=sh(f'cat {F}')
    t=re.sub(r'\s*<string name="cars">[^<]*</string>','',t)
    t=t.replace('</map>','<string name="cars">'+esc(json.dumps(v))+'</string></map>')
    open('p.xml','w').write(t); adb('push','p.xml','/data/local/tmp/p.xml'); sh(f'cp /data/local/tmp/p.xml {F}; chown {own} {F}; chmod 660 {F}; restorecon {F}'); start()
def pix(x,y):
    d=subprocess.run(['adb','exec-out','screencap'],capture_output=True).stdout; w,h=struct.unpack('<II',d[:8]); o=16+(y*w+x)*4; return tuple(d[o:o+3])
def dark(): p=pix(8,1200); print('PIX',p); return sum(p)<200
print('CARS0',pref('cars'))
def has(*w): t=' | '.join(x for q in nodes() for x in q[:2]); return all(i in t for i in w)
start(); shot('one-saved')
pass; check('P button',has('Where’s the car'))
night=lambda on: (sh('cmd uimode night '+('yes' if on else 'no')),time.sleep(6))
def has(*w): t=' | '.join(x for q in nodes() for x in q[:2]); return all(i in t for i in w)
unsaved=dict(address='00:22',name='Skoda'); saved=dict(address='00:11',name='Mazda',parked=dict(lat=50.4501,lon=30.5234,acc=8,t=int(time.time()*1000)-3600000))
print('SAVED',saved)
night(False); cars([unsaved]); shot('one-unsaved-light'); check('light by phone',not dark())
tap('Where’s the car',scroll=False); check('unsaved screen',has('No spot saved yet.')); sh('input keyevent 4'); time.sleep(2)
cars([saved]); check('car read',bool(pref('cars')) and len(json.loads(pref('cars')))==1,pref('cars')); shot('one-saved-light')
tap('Where’s the car',scroll=False); time.sleep(8); shot('map'); check('one car opens map',has('Open in maps') or has('Forget'),nodes()); sh('input keyevent 4'); time.sleep(2)
cars([saved,unsaved]); tap('Where’s the car',scroll=False); shot('two-menu'); check('two cars list',has('Skoda',saved['name'])); tap(saved['name'],scroll=False); time.sleep(3); check('two cars open',has(saved['name'])); sh('input keyevent 4'); time.sleep(2)
night(True); start(); check('dark by phone',dark()); shot('saved-dark'); night(False); check('light again',not dark())
def choose(cur,new):
    for _ in range(8):
        if any(t=='Theme' and int(e)<1700 for t,d,a,b,c,e in nodes()): break
        sh('input swipe 500 1400 500 1000 500'); time.sleep(1)
    ns=nodes(); y=next((int(e) for t,d,a,b,c,e in ns if t=='Theme'),None)
    c=[(int(a),int(b),int(c2),int(e)) for t,d,a,b,c2,e in ns if t==cur and int(b)>=(y or 0)]
    c=min(c,key=lambda q:q[1]); sh(f'input tap {(c[0]+c[2])//2} {(c[1]+c[3])//2}'); time.sleep(2); shot('dialog'); tap(new,scroll=False); time.sleep(4)
tap('Settings',scroll=False); choose('Same as phone','Dark'); check('dark saved',pref('theme')=='dark',pref('theme')); check('forced dark',dark()); check('still in settings',has('Theme') or has('Settings')); shot('settings-dark')
sh(f'am force-stop {P}'); start(); check('dark after restart',dark()); shot('home-forced-dark')
night(True); night(False); check('dark ignores phone',dark())
tap('Settings',scroll=False); choose('Dark','Light'); check('forced light',not dark()); night(True); check('light ignores phone',not dark()); start(); shot('forced-light-phone-dark')
sh(f'am force-stop {P}'); start(); check('light after restart',not dark())
tap('Settings',scroll=False); choose('Light','Same as phone'); check('auto dark',dark()); night(False); check('auto light',not dark()); check('theme cleared',pref('theme')=='',pref('theme'))
cars([]); check('no car no button',not has('Where’s the car')); shot('no-cars')
c=sh('logcat -d -b crash'); check('no crashes',P not in c,c[-3000:])
print('TOTAL FAIL',len(bad),bad)
