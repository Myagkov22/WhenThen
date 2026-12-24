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
def log(): return [(e['r'],e['w']) for e in json.loads((pref('log') or ['[]'])[0])]
def cars(): return pref('cars')
print(sh('appops set com.android.shell android:mock_location allow; cmd location providers add-test-provider gps --supportsSpeed --supportsBearing --supportsAltitude; cmd location providers set-test-provider-enabled gps true; cmd location providers 2>&1 | head -5'))
def fix(lat,lon,acc): return sh(f'cmd location providers set-test-provider-location gps --location {lat},{lon} --accuracy {acc}')
print('FIX',fix(50.40,30.50,90))
def park(seq,label):
    print('SVC',sh(f'am start-foreground-service -n {P}/.event.ParkingService --es address 00:11').strip()); t=time.time()
    for a in seq:
        fix(50.40+a/1e6,30.50,a); time.sleep(3)
    while 'ParkingService' in sh(f'dumpsys activity services {P}') and time.time()-t<40: fix(50.40+seq[-1]/1e6,30.50,seq[-1]); time.sleep(1.5)
    print('PARK',label,'sec',round(time.time()-t),log()[:2],cars())
sh('input keyevent 3')
park([90,70,60,12],'good'); park([95,80,70],'blink-worse')
sh(f'am start -n {P}/.MainActivity'); time.sleep(4); shot('home-park')
tap('R3',scroll=False); tap('Дача',scroll=False); tap('Нове місце на карті',scroll=False); time.sleep(8)
tap('Я тут',scroll=False)
for a in (90,70): fix(50.40,30.50,a); time.sleep(1.5)
shot('refining')
for i in range(12): fix(50.40,30.50,65); time.sleep(1.5)
time.sleep(3); shot('rough')
tap('Я тут',scroll=False)
for a in (60,30,9): fix(50.41,30.51,a); time.sleep(1.5)
shot('good')
tap('Я тут',scroll=False); fix(50.40,30.50,80); time.sleep(1); sh('input tap 700 700'); time.sleep(2); shot('tapped'); 
for i in range(3): fix(50.40,30.50,10); time.sleep(1)
shot('tapped-stays')
sh('input keyevent 4'); time.sleep(1); sh('input keyevent 4'); time.sleep(1); sh('input keyevent 4'); time.sleep(1)
# машина далеко й приблизно
def far():
    print(sh(f'am start-foreground-service -n {P}/.event.ParkingService --es address 00:11').strip()[-40:])
    for i in range(13): fix(50.55,30.70,120); time.sleep(1.5)
far(); time.sleep(4); print('PARK far',log()[:2],cars()); sh(f'am start -n {P}/.MainActivity'); time.sleep(3); shot('home-rough'); tap('Mazda',scroll=False); time.sleep(8); shot('car-rough')
print('CRASH',sh('logcat -d -b crash')[-4000:]); print('LOGCAT',sh("logcat -d -s WhenThen | tail -5"))
