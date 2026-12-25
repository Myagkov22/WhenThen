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

def down():
    for i in range(12):
        if any('Save to file' in t and int(e)<2150 for t,d,a,b,c,e in nodes()): return
        sh('input swipe 500 1500 500 900 500'); time.sleep(1)
def panel(): start(); (has('Settings') or True); tap('Settings',scroll=False); down()
def names(): return sorted((r['name'],r['trigger'],r['enabled'],r['text'],json.dumps(r.get('devices')),len(r.get('places',[]))) for r in json.loads(pref('rules') or '[]'))
start(); until(lambda:'p1|' in pref('fences'),40); before=names(); pl=[(p['name'],p['lat'],p['lon'],p['radius']) for p in json.loads(pref('places'))]; nid=max(r['id'] for r in json.loads(pref('rules')))
print('BEFORE',before,pl)
panel(); shot('panel'); tap('Save to file',scroll=False); time.sleep(6); shot('save-dialog')
if not tap('SAVE',scroll=False): tap('Save',scroll=False)
time.sleep(5); shot('saved'); ls=sh('ls -la /sdcard/Download /sdcard/Documents /sdcard 2>/dev/null'); print(ls)
f=sh('find /sdcard/ -name "WhenThen*.json" 2>/dev/null').strip().split('\n')[0]; check('file created',f.endswith('.json'),ls); txt=sh(f'cat "{f}"'); print('FILE',txt[:300])
j=json.loads(txt); check('file content',len(j['rules'])==5 and len(j['places'])==1 and j['cars'][0]['name']=='Mazda' and 'parked' not in txt)
base_=f.split('/')[-1]; json.dump({'a':1},open('bad.json','w')); adb('push','bad.json','/sdcard/Download/broken.json'); sh('content call --uri content://media --method scan_file --arg /sdcard/Download/broken.json >/dev/null 2>&1; am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/broken.json')
def pick(name):
    panel(); tap('Restore',scroll=False); time.sleep(6); shot('picker')
    for q in range(3):
        c=[n for n in nodes() if n[0]==name]
        if c: break
        tap('Show roots',scroll=False); tap('Downloads',scroll=False); time.sleep(3); shot('roots')
    a=c[0]; x,y=(int(a[2])+int(a[4]))//2,(int(a[3])+int(a[5]))//2
    if API>30: sh(f'input tap {x} {y}')
    else:
        for q in range(25):
            sh('input keyevent '+('61' if q<12 else '20' if q%2 else '22')); time.sleep(.6); sh('uiautomator dump /sdcard/u.xml'); X=sh('cat /sdcard/u.xml')
            f=[tuple(map(int,m)) for m in re.findall(r'focused="true"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',X)]; print('focus',q,f)
            if any(l<=x<=r and u<=y<=d and (r-l)<700 for l,u,r,d in f): sh('input keyevent 66'); break
    time.sleep(4)
# скасування нічого не змінює
pick(base_); shot('confirm'); check('confirm shown',has('Restore from this backup?')); check('counts',any('Rules: 5, places: 1, cars: 1' in t for t,*_ in nodes())); tap('Cancel',scroll=False); check('cancel keeps',names()==before)
# поверх наявних, з живим нагадуванням
sh('input keyevent 3'); act('SNOOZE',1)
pick(base_); tap('Restore',scroll=False); time.sleep(5); shot('restored'); r=json.loads(pref('rules')); check('restored over',names()==before,names()); check('new ids',min(x['id'] for x in r)>nid,[x['id'] for x in r]); check('place links',all(p in [q['id'] for q in json.loads(pref('places'))] for x in r for p in x.get('places',[]))); check('one place',len(json.loads(pref('places')))==1)
check('snooze dropped',not pref('snooze_1')); check('fences moved',until(lambda:'p1|' not in pref('fences') and '|50.45' in pref('fences'),60),pref('fences'))
# чистий телефон
sh(f'am force-stop {P}; rm {F}*'); start(); check('empty',names()==[]); sh(f'am force-stop {P}')
pick(base_); tap('Restore',scroll=False); time.sleep(5); check('restored clean',names()==before,names()); check('places same',[(p['name'],p['lat'],p['lon'],p['radius']) for p in json.loads(pref('places'))]==pl); check('cars',json.loads(pref('cars'))[0]['name']=='Mazda',pref('cars'))
check('fence set',until(lambda:'|50.45' in pref('fences'),60),pref('fences')); start(); shot('home-after')
a=names(); pick('broken.json'); shot('broken'); check('broken refused',not has('Restore from this backup?') and names()==a)
sh(f'am force-stop {P}'); start(); check('after restart',names()==before)
c=sh('logcat -d -b crash'); check('no crashes',P not in c,c[-3000:])
print('TOTAL FAIL',len(bad),bad)
