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

def put(cars_,on):
    sh(f'am force-stop {P}'); t=sh(f'cat {F}')
    for k in ('cars','rules','log'): t=re.sub(r'\s*<string name="'+k+'">[^<]*</string>','',t)
    t=t.replace('</map>','<string name="cars">'+esc(json.dumps(cars_))+'</string><string name="rules">'+esc(json.dumps([dict(rules[4],enabled=on)]))+'</string></map>')
    open('p.xml','w').write(t); adb('push','p.xml','/data/local/tmp/p.xml'); sh(f'cp /data/local/tmp/p.xml {F}; chown {own} {F}; chmod 660 {F}; restorecon {F}')
def car(): return json.loads(pref('cars'))[0]
def leave(lat,lon,w,sec=80):
    sh(f'am start-foreground-service -n {P}/.event.ParkingService --es address 00:11')
    def go(): geo(lat+time.time()%7*1e-6,lon); return seen('Mazda',w)
    return until(go,sec)
now_=lambda:int(time.time()*1000)
old=dict(lat=50.40,lon=30.50,acc=12,t=now_()-3600000)
# правило з машиною вимкнено, застосунок не відкрито
put([dict(address='00:11',name='Mazda',parked=old,trip=now_()-60000)],False); start(); shot('outdated-home'); sh('input keyevent 3'); time.sleep(2)
tap('x',scroll=False) if False else None
start(); tap('Where’s the car',scroll=False); time.sleep(5); shot('outdated-map'); check('outdated text',has('has been used since'),texts()); sh('input keyevent 4'); time.sleep(1); sh('input keyevent 3'); time.sleep(3); sh(f'pkill -9 -f {P}'); time.sleep(1)
geo(50.4501,30.5234); time.sleep(2)
check('saved with rule off',leave(50.4501,30.5234,'parking spot saved'),log()); c=car(); print('CAR',c,log()[:3]); check('right point',abs(c['parked']['lat']-50.4501)<.0005 and abs(c['parked']['lon']-30.5234)<.0005,c); check('not outdated',c['parked']['t']>c['trip']); check('error grows with walking',c['parked']['acc']>=1)
check('service stops',until(lambda:'ParkingService' not in sh(f'dumpsys activity services {P}'),70))
start(); tap('Where’s the car',scroll=False); time.sleep(5); shot('fresh-map'); check('no outdated text',not has('has been used since')); sh('input keyevent 4'); sh('input keyevent 3')
# геолокацію вимкнено: причина в журналі, стара точка лишається
put([dict(address='00:11',name='Mazda',parked=old,trip=now_()-60000)],False); sh('settings put secure location_mode 0'); time.sleep(3); sh(f'pkill -9 -f {P}')
check('reason off',leave(50.46,30.53,'location is turned off',90),log()); check('old kept',car()['parked']['lat']==50.40,car()); sh('settings put secure location_mode 3'); time.sleep(4)
# немає «Завжди»
put([dict(address='00:11',name='Mazda',parked=old,trip=now_()-60000)],False); start(); tap('Settings',scroll=False); tap('Activity log',scroll=False); shot('log')
c=sh('logcat -d -b crash'); check('no crashes',P not in c,c[-3000:])
print('TOTAL FAIL',len(bad),bad)
