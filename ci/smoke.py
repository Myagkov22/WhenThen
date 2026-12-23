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
rules=[dict(base,id=1,name='Old BT',address='00:11:22:33:44:55',deviceName='Mazda'),dict(base,id=2,name='Old WiFi',source='WIFI',address='Home',deviceName='Home')]
esc=lambda s:s.replace('&','&amp;').replace('"','&quot;')
x=f'''<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="rules">{esc(json.dumps(rules))}</string><int name="nextId" value="3" />
<string name="carAddress">00:11:22:33:44:55</string><string name="carName">Mazda</string>
<string name="parked">{esc(json.dumps(dict(lat=50.4501,lon=30.5234,acc=12,t=int(time.time()*1000))))}</string></map>'''
open('p.xml','w').write(x); f=f'/data/data/{P}/shared_prefs/whenthen.xml'
adb('push','p.xml','/data/local/tmp/p.xml'); own=sh(f'stat -c %u:%g /data/data/{P}').strip()
print(sh(f'mkdir -p /data/data/{P}/shared_prefs; cp /data/local/tmp/p.xml {f}; chown -R {own} /data/data/{P}/shared_prefs; chmod 660 {f}; restorecon -R /data/data/{P}'))
adb('logcat','-c')
sh(f'am start -n {P}/.MainActivity'); time.sleep(6); shot('home')
tap('Де машина',scroll=False); time.sleep(15); shot('parking'); sh('input keyevent 4'); time.sleep(2)
tap('Old WiFi',scroll=False); shot('old-wifi'); tap('Home',scroll=False); time.sleep(2); shot('networks')
sh(f'am force-stop {P}'); sh(f'am start -n {P}/.MainActivity'); time.sleep(6)
tap('Нове правило',scroll=False); shot('new'); tap('Місце на карті',scroll=False); tap('Вибрати на карті',scroll=False); time.sleep(18); shot('map')
tap('Я тут',scroll=False); time.sleep(9); shot('here')
sh('input tap 400 700'); time.sleep(2); shot('tapped'); tap('Я тут',scroll=False); time.sleep(9)
tap('Готово',scroll=False); shot('edit')
tap('Заголовок'); sh('input text ZoneTest'); sh('input keyevent 4'); time.sleep(1)
tap('Вибрати, наприклад навігатор'); time.sleep(5); shot('apps'); tap('Settings'); tap('Відкривати самому'); shot('auto')
tap('Лише один раз'); shot('once'); tap('Зберегти',scroll=False); time.sleep(4); shot('saved')
tap('Налаштування',scroll=False); shot('settings'); sh('input keyevent 4')
G='com.google.android.apps.maps'
for q in ['ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','POST_NOTIFICATIONS']: sh(f'pm grant {G} android.permission.{q}')
sh('input keyevent 3'); sh(f'monkey -p {G} -c android.intent.category.LAUNCHER 1'); time.sleep(25); shot('maps')
for w in ['SKIP','Skip','Got it','Re-center map to your location']:
    for t,d,x1,y1,x2,y2 in nodes():
        if w in (t,d): sh(f'input tap {(int(x1)+int(x2))//2} {(int(y1)+int(y2))//2}'); time.sleep(5); break
shot('maps2'); print('FENCES',re.findall('name="fences">([^<]*)',sh(f'cat {f}')))
for i in range(36): geo(50.50+i*1e-5,30.60); time.sleep(5)
for i in range(48):
    geo(50.4501+i%2*1e-5,30.5234); time.sleep(5)
    if 'ZoneTest' in sh('dumpsys notification --noredact'): print('FIRED after',i*5); break
shot('fired'); print('GEOF',sh('dumpsys activity service com.google.android.gms/com.google.android.location.internal.GoogleLocationManagerService | grep -iE "geofence|whenthen" | head -30')); print('TOP',re.findall('topResumedActivity.*',sh('dumpsys activity activities')))
print('LOG',re.findall('name="log">([^<]*)',sh(f'cat {f}')))
print('RULES',re.findall('name="rules">([^<]*)',sh(f'cat {f}')))
c=sh('logcat -d -b crash'); print('CRASH',c[-4000:])
print('LOGCAT',sh(f"logcat -d | grep -iE 'mbgl|maplibre|whenthen|AndroidRuntime' | grep -E ' [EF] ' | tail -30"))
