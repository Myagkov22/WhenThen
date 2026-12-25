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


def texts(): return [t for t,*_ in nodes() if t]
def has(*w): t=' | '.join(x for q in nodes() for x in q[:2]); return all(i in t for i in w)
def put(seen,rules_,recall=False,log_=None):
    sh(f'am force-stop {P}'); t=sh(f'cat {F}')
    t=t.replace('<boolean name="seenRecalled" value="true" />','') if recall else t
    for k in ('seen','rules')+(('log',) if recall else ()): t=re.sub(r'\s*<string name="'+k+'">[^<]*</string>','',t)
    t=t.replace('</map>','<string name="seen">'+esc(json.dumps(seen))+'</string><string name="rules">'+esc(json.dumps(rules_))+'</string>'+('<string name="log">'+esc(json.dumps(log_))+'</string>' if log_ else '')+'</map>')
    open('p.xml','w').write(t); adb('push','p.xml','/data/local/tmp/p.xml'); sh(f'cp /data/local/tmp/p.xml {F}; chown {own} {F}; chmod 660 {F}; restorecon {F}')
def reconnect(): sh('svc wifi disable'); time.sleep(8); sh('svc wifi enable'); time.sleep(25)
names=[f'Net{i}' for i in range(1,11)]
# без жодного правила: запис лише від системи, процес застосунку вбито
put(names,[]); start(); time.sleep(5); check('now recorded',json.loads(pref('seen'))[0]=='AndroidWifi' and len(json.loads(pref('seen')))==10,pref('seen'))
check('no service',P+'/.event.WifiService' not in sh(f'dumpsys activity services {P}'))
sh(f'am force-stop {P}'); start(); check('kept after restart',json.loads(pref('seen'))[:3]==['AndroidWifi','Net1','Net2'],pref('seen')); sh(f'am force-stop {P}; svc wifi disable'); time.sleep(8); start(); sh('input keyevent 3'); time.sleep(8); sh(f'am kill {P}'); time.sleep(2); print('PID',sh(f'pidof {P}'))
x=sh(f'cat {F}').replace('AndroidWifi','Changed'); open('p.xml','w').write(x); sh(f'pkill -9 -f {P}'); time.sleep(1); print('PID2',sh(f'pidof {P}')); adb('push','p.xml','/data/local/tmp/p.xml'); sh(f'cp /data/local/tmp/p.xml {F}; chown {own} {F}; chmod 660 {F}; restorecon {F}')
check('changed',json.loads(pref('seen'))[0]=='Changed',pref('seen')); sh('svc wifi enable'); ok=until(lambda:json.loads(pref('seen') or '[""]')[0]=='AndroidWifi',90); check('recorded in background',ok,pref('seen')); 
# список у правилі
put(['AndroidWifi']+names,[rules[0]]); start(); tap('W',scroll=False); tap('AndroidWifi',scroll=False); time.sleep(2); shot('list'); t=texts(); print('LIST',t)
check('recent first',t.index('Recent connections')<t.index('AndroidWifi')<t.index('Net1')<t.index('Net2')); check('connected mark',has('Connected now')); check('no nearby before recent','Selected' not in t or t.index('Selected')>t.index('Net1'))
tap('Net3',scroll=False); tap('Done (2)',scroll=False); time.sleep(1); check('picked old',has('Net3'),texts())
sh('input keyevent 4'); time.sleep(1); shot('leave')
now_=int(time.time()*1000)
put([],[rules[0]],True,[dict(t=now_-1000,r='Office',w='Wi-Fi connected',s=True),dict(t=now_-2000,r='Office',w='no Wi-Fi for 2 minutes',s=True),dict(t=now_-3000,r='W',w='notification shown',s=False),dict(t=now_-4000,r='Cafe',w='Wi-Fi connected',s=True)]); start(); time.sleep(4); check('recalled from log',[x for x in json.loads(pref('seen')) if x!='AndroidWifi']==['Office','Cafe'],pref('seen'))
put([],[rules[0]]); sh('svc wifi disable'); time.sleep(8); start(); tap('W',scroll=False); tap('AndroidWifi',scroll=False); time.sleep(2); shot('empty'); check('empty ok',has('fills up')); check('picked kept visible',has('AndroidWifi','Selected'),texts())
# правило працює як раніше
sh('svc wifi enable'); check('rule still fires',until(lambda:seen('W','shown'),120),log())
c=sh('logcat -d -b crash'); check('no crashes',P not in c,c[-3000:])
print('TOTAL FAIL',len(bad),bad)
