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
x=f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"rules\">{esc(json.dumps(rules,ensure_ascii=False))}</string><int name=\"nextId\" value=\"5\" /><string name=\"fences\">[&quot;1|50.4501|30.5234|150&quot;]</string></map>"
open('p.xml','w').write(x); f=f'/data/data/{P}/shared_prefs/whenthen.xml'
adb('push','p.xml','/data/local/tmp/p.xml'); own=sh(f'stat -c %u:%g /data/data/{P}').strip()
sh(f'mkdir -p /data/data/{P}/shared_prefs; cp /data/local/tmp/p.xml {f}; chown -R {own} /data/data/{P}/shared_prefs; chmod 660 {f}; restorecon -R /data/data/{P}'); adb('logcat','-c')
sh(f'am start -n {P}/.MainActivity'); time.sleep(8); shot('home')
print('MIG places',pref('places')); print('MIG rules',[ (r['name'],r['places']) for r in json.loads(pref('rules')[0])]); print('MIG fences',pref('fences'))
tap('R3',scroll=False); shot('edit'); tap('Дача',scroll=False); shot('list'); tap('Дім',scroll=False); shot('two')
tap('Нове місце на карті',scroll=False); time.sleep(12); tap('Я тут',scroll=False); time.sleep(8)
sh('uiautomator dump /sdcard/u.xml'); m=re.search(r'Радіус[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',sh('cat /sdcard/u.xml'))
if m: sh(f'input tap 1030 {int(m[4])+75}'); time.sleep(7)
shot('r10'); typ('Назва місця','Office'); shot('named'); tap('Готово',scroll=False); shot('list3')
tap('Готово: 3',scroll=False); shot('edit3'); tap('Зберегти',scroll=False); time.sleep(4); shot('home2')
print('AFTER rules',[ (r['name'],r['places']) for r in json.loads(pref('rules')[0])],pref('places'),pref('fences'))
tap('R1',scroll=False); tap('Дім',scroll=False); tap('Змінити «Дім»',scroll=False); time.sleep(8); shot('change'); tap('Видалити місце',scroll=False); shot('used'); tap('Зрозуміло',scroll=False)
sh('uiautomator dump /sdcard/u.xml'); m=re.search(r'Радіус[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',sh('cat /sdcard/u.xml'))
if m: sh(f'input tap 300 {int(m[4])+75}'); time.sleep(3)
tap('Готово',scroll=False); shot('asksave'); tap('Змінити',scroll=False); time.sleep(4); shot('changed'); print('CHANGED places',pref('places'),pref('fences'))
sh('input keyevent 4'); time.sleep(1); sh('input keyevent 4'); time.sleep(1)
# нове місце без правил можна видалити
tap('Нове правило',scroll=False); tap('Місце на карті',scroll=False); tap('Вибрати місце',scroll=False); tap('Нове місце на карті',scroll=False); time.sleep(8); tap('Я тут',scroll=False); time.sleep(8); tap('Готово',scroll=False); shot('unnamed')
tap('Змінити «Місце 4»',scroll=False); time.sleep(5); tap('Видалити місце',scroll=False); shot('del'); tap('Видалити',scroll=False); time.sleep(2); shot('deleted'); print('DELETED places',pref('places'))
sh('input keyevent 4'); time.sleep(1); shot('draft'); sh('input keyevent 4'); time.sleep(1); tap('Вийти',scroll=False); shot('home3')
# вхід і вихід
G='com.google.android.apps.maps'
for q in ['ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','POST_NOTIFICATIONS']: sh(f'pm grant {G} android.permission.{q}')
sh('input keyevent 3'); sh(f'monkey -p {G} -c android.intent.category.LAUNCHER 1'); time.sleep(25)
for w in ['SKIP','Skip','Got it','Re-center map to your location']:
    for t,d,x1,y1,x2,y2 in nodes():
        if w in (t,d): sh(f'input tap {(int(x1)+int(x2))//2} {(int(y1)+int(y2))//2}'); time.sleep(5); break
shot('maps')
def log(): return [(e['r'],e['w'],bool(e.get('s'))) for e in json.loads((pref('log') or ['[]'])[0])]
for lat,lon,label,secs in [(50.2,30.0,'far',150),(50.6,30.9,'dacha',200),(50.4501,30.5234,'home',200),(50.2,30.0,'far2',240)]:
    for i in range(secs//5): geo(lat+i%2*1e-5,lon); time.sleep(5)
    print('GEO',label,log()); print('NOTIF',re.findall(r'Hello [^)\n]*',sh('dumpsys notification --noredact')))
    if label=='home': shot('fired')
print('CRASH',sh('logcat -d -b crash')[-4000:])
