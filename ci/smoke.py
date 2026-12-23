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
print(adb('root').stdout); time.sleep(5); adb('wait-for-device')
print(adb('install','-r','-g','app.apk'))
for p in ['ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','ACCESS_BACKGROUND_LOCATION','POST_NOTIFICATIONS','BLUETOOTH_CONNECT']: sh(f'pm grant {P} android.permission.{p}')
sh(f'appops set {P} SYSTEM_ALERT_WINDOW allow'); sh('settings put secure location_mode 3')
geo(50.4501,30.5234)
sh(f'am start -n {P}/.MainActivity'); time.sleep(6); sh(f'am force-stop {P}')
# стан, як після 0.3: старі правила без нових полів
base=dict(enabled=True,trigger='CONNECT',title='T',text='Hello',sound=True,repeat=False,cooldown=True,window=False,to=660,days=[1,2,3,4,5]); base['from']=360
rules=[dict(base,id=1,name='Old BT',address='00:11:22:33:44:55',deviceName='Mazda'),dict(base,id=2,name='Old WiFi',source='WIFI',address='AndroidWifi',deviceName='AndroidWifi',networks=['AndroidWifi'])]
esc=lambda s:s.replace('&','&amp;').replace('"','&quot;')
x=f'''<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="rules">{esc(json.dumps(rules))}</string><int name="nextId" value="3" />
<string name="carAddress">00:11:22:33:44:55</string><string name="carName">Mazda</string>
<string name="parked">{esc(json.dumps(dict(lat=50.4501,lon=30.5234,acc=12,t=int(time.time()*1000))))}</string></map>'''
open('p.xml','w').write(x); f=f'/data/data/{P}/shared_prefs/whenthen.xml'
adb('push','p.xml','/data/local/tmp/p.xml'); own=sh(f'stat -c %u:%g /data/data/{P}').strip()
print(sh(f'mkdir -p /data/data/{P}/shared_prefs; cp /data/local/tmp/p.xml {f}; chown -R {own} /data/data/{P}/shared_prefs; chmod 660 {f}; restorecon -R /data/data/{P}'))
sh('cmd wifi set-wifi-enabled enabled')
adb('logcat','-c')
sh(f'am start -n {P}/.MainActivity'); time.sleep(6); shot('home')
tap('Mazda',scroll=False); time.sleep(10); shot('parking'); sh('input keyevent 4'); time.sleep(2)
def long(text):
    for t,d,a,b,c,e in nodes():
        if t==text: x=(int(a)+int(c))//2; y=(int(b)+int(e))//2; sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(2); return
    print('NOT FOUND long',text)
long('Old BT'); shot('menu'); tap('Клонувати',scroll=False); time.sleep(2); shot('clone'); print('KEYBOARD','mInputShown=true' in sh('dumpsys input_method')); sh('input keyevent 4'); time.sleep(1)
tap('Mazda',scroll=False); time.sleep(2); shot('devices'); tap('Готово',scroll=False); tap('Зберегти',scroll=False); time.sleep(2); shot('cloned')
tap('Нове правило',scroll=False); tap('Wi-Fi',scroll=False); shot('tiles-wifi'); tap('Місце на карті',scroll=False); tap('Коли піду',scroll=False); shot('tiles-place')
tap('Вибрати на карті',scroll=False); time.sleep(15); tap('Я тут',scroll=False); time.sleep(9); shot('r150')
b=[(int(a),int(y),int(c),int(e)) for a,y,c,e in re.findall(r'class="android.widget.SeekBar"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',sh('cat /sdcard/u.xml'))]
print('SLIDER',b)
sh('input swipe 200 1600 200 1600 50')
sh('uiautomator dump /sdcard/u.xml'); x=sh('cat /sdcard/u.xml'); m=re.search(r'Радіус[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
if m:
    y=int(m[4])+75
    sh(f'input tap 1030 {y}'); time.sleep(6); shot('r5km'); sh(f'input tap 500 {y}'); time.sleep(6); shot('rmid')
tap('Готово',scroll=False); shot('edit-place'); sh('input keyevent 4'); tap('Вийти',scroll=False)
tap('Налаштування',scroll=False); shot('settings'); tap('Змінити'); shot('cars')
sh('input keyevent 4')
def svc(): return 'WifiService' in sh(f'dumpsys activity services {P}')
def alarm(): return re.findall('TICK',sh(f'dumpsys alarm | grep {P}'))[:1]
print('TIME',sh('date').strip(),'SVC before',svc(),'ALARM',alarm())
sh('input swipe 500 700 500 1900 300'); time.sleep(1); shot('settings-top'); tap('Без звуку й вібрації',scroll=False); time.sleep(3); shot('quiet')
print('SVC quiet',svc(),'ALARM',alarm())
tap('Не стежити за Wi-Fi й місцями',scroll=False); time.sleep(3); print('SVC quiet, no pause',svc())
tap('Без звуку й вібрації',scroll=False); time.sleep(3); print('SVC after',svc(),'ALARM',alarm())
sh('input keyevent 3')
def ops(): return re.sub(r'\s+',' ',sh(f'appops get {P} FINE_LOCATION'))
print('OPS0',ops())
for i in range(12):
    time.sleep(15); sh('cmd wifi start-scan')
print('OPS1',ops())
sh('svc wifi disable'); time.sleep(150); sh('svc wifi enable'); time.sleep(30)
print('OPS2',ops())
shot('end')
x=sh(f'cat {f}').replace('&quot;','"')
print('LOG',re.findall('name="log">([^<]*)',x)); print('RULES',re.findall('name="rules">([^<]*)',x)); print('CARS',re.findall('name="cars">([^<]*)',x))
print('CRASH',sh('logcat -d -b crash')[-4000:])
