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
def shown(): return {int(k.split('|')[2]) for k in sh('cmd notification list').split() if k.count('|')>=3 and P in k}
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
start(); shot('home')
check('migration',len(json.loads(pref('places') or '[]'))==1 and json.loads(pref('rules'))[2]['places']==[1],pref('places'))
check('fences registered',until(lambda:'p1|' in pref('fences'),40),pref('fences'))
check('wifi baseline silent',until(lambda:'AndroidWifi' in pref('present'),40) and 1 not in shown(),pref('present'))
# Wi-Fi: вихід і повернення
def offon(label):
    a,b=count('WD','notification shown'),count('W','notification shown')
    sh('svc wifi disable'); check(label+' wifi leave push',until(lambda:count('WD','notification shown')>a,190),log()[:4]); check(label+' leave visible',2 in shown(),shown())
    sh('svc wifi enable'); check(label+' wifi arrive push',until(lambda:count('W','notification shown')>b,90),log()[:4]); check(label+' arrive visible',1 in shown(),shown())
offon('first')
act('SWIPED',2); check('repeat comes back',2 in shown(),shown())
# відкладено + перезавантаження
def again(): return count('W','reminded again')
def snoozed(label,do,wait=420):
    n=again(); act('SNOOZE',1); t=time.time(); check(label+' snooze hides',1 not in shown(),shown()); do()
    check(label+' alarm restored',alarms('REMIND') or again()>n)
    ok=until(lambda:again()>n,wait); check(label+' reminded again',ok,log()[:4]); print('AFTER',label,round(time.time()-t),'s'); check(label+' visible',1 in shown(),shown()); check(label+' once',again()==n+1,again()-n)
def reboot():
    adb('reboot'); time.sleep(15); ready()
snoozed('plain',lambda:None)

print('OLD',shown_old(),'NEW',shown()); print('LINES',[l[:230] for l in sh('dumpsys notification --noredact').split(chr(10)) if P in l and 'id=' in l][:12])
act('DONE',2)
# примусова зупинка: будильники зникають, нагадуємо при відкритті
sh('svc wifi disable'); until(lambda:count('WD','notification shown')>=2,190); sh('svc wifi enable'); until(lambda:1 in shown(),90)
n=again(); act('SNOOZE',1); print('BEFORE',pref('active_1'),pref('snooze_1'),time.time()); sh(f'am force-stop {P}'); time.sleep(375); print('STOPPED',pref('active_1'),pref('snooze_1'),shown()); start(); print('OPENED',pref('active_1'),pref('snooze_1'),sh('date +%s'),shown(),log()[:2]); check('overdue on open',until(lambda:again()>n,10),log()[:3]); sh('input keyevent 3')

print('LOCSET',sh('settings get secure location_mode'),sh('settings get global network_location_opt_in'),sh('settings get secure location_providers_allowed'),sh('dumpsys location | grep -iE "network provider|enabled" | head -8'),sh('dumpsys package com.google.android.gms | grep versionName | head -2'))
for k,v in (('secure','network_location_opt_in'),('global','network_location_opt_in'),('secure','location_accuracy')): sh(f'settings put {k} {v} 1')
sh('settings put secure location_mode 0'); time.sleep(3); sh('settings put secure location_mode 3'); time.sleep(5); sh(f'am broadcast -n {P}/.event.StartReceiver -a {P}.TICK'); time.sleep(10); print('FENCE2',pref('fences'))
print('GMSLOG',sh("logcat -d | grep -iE 'geofenc|whenthen' | tail -25"))
print('TOTAL FAIL',len(bad),bad)
