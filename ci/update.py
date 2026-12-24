import subprocess,time,re,json,os,hashlib
P='com.myagkov.whenthen'; os.makedirs('shots',exist_ok=True); n=0
def adb(*a): r=subprocess.run(['adb',*a],capture_output=True,text=True,timeout=240); return (r.stdout+r.stderr).strip()
def sh(c): return adb('shell',c)
def shot(name):
    global n; n+=1; open(f'shots/{n:02d}-{name}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
def nodes():
    for _ in range(4):
        sh('uiautomator dump /sdcard/u.xml'); x=sh('cat /sdcard/u.xml')
        if '<node' in x: return re.findall(r'<node[^>]*?text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
        time.sleep(2)
    return []
def tap(text,scroll=True,starts=False):
    for i in range(7):
        for t,d,a,b,c,e in nodes():
            if text in (t,d) or (starts and t.startswith(text)): sh(f'input tap {(int(a)+int(c))//2} {(int(b)+int(e))//2}'); time.sleep(3); print('tap',text); return True
        if not scroll: break
        sh('input swipe 500 1600 500 700 300'); time.sleep(1)
    print('NOT FOUND',text); shot('missing'); return False
def ver(): return re.findall(r'versionCode=(\d+)|versionName=(\S+)',sh(f'dumpsys package {P}'))[:2]
def serve(name,code,title):
    d=open(name,'rb').read()
    json.dump(dict(tag_name=f'build-{code}',body='Тестове оновлення',assets=[dict(name=title+'.apk',size=len(d),digest='sha256:'+hashlib.sha256(d).hexdigest(),browser_download_url=f'http://10.0.2.2:8000/{name}')]),open('latest.json','w'))
serve('v2.apk',200,'WhenThen-9.0'); subprocess.Popen(['python3','-m','http.server','8000'],stdout=open('http.log','w'),stderr=subprocess.STDOUT)
adb('root'); time.sleep(5); adb('wait-for-device')
for t in ['t','perm','all','33']:
    adb('install','v1.apk'); print('INSTALL try',t,adb('install','-r',f'try-{t}.apk')[-300:].replace(chr(10),' '))
    print('INSTALL try',t,'then old key',adb('install','-r','attack.apk')[-300:].replace(chr(10),' ')); adb('uninstall',P)
print('INSTALL old',adb('install','-g','v1.apk')[-60:])
sh(f'am start -n {P}/.MainActivity'); time.sleep(8); shot('home-update')
tap('Нове правило',False); sh('input keyevent 4'); time.sleep(1)
print('VER before',ver())
f=f'/data/data/{P}/shared_prefs/whenthen.xml'; sh(f'touch /data/data/{P}/files/marker')
tap('Оновити',starts=True); shot('unknown-sources')
sh(f'appops set {P} REQUEST_INSTALL_PACKAGES allow'); sh(f'am start -n {P}/.MainActivity'); time.sleep(3)
tap('Оновити',starts=True); time.sleep(12); shot('confirm')
tap('Update',False) or tap('Оновити',False); time.sleep(20); shot('after')
print('VER after',ver(),'MARKER',sh(f'ls /data/data/{P}/files/marker'))
serve('v3.apk',300,'WhenThen-9.1'); sh(f'am start -n {P}/.MainActivity'); time.sleep(6)
sh('input keyevent 4'); sh(f'am force-stop {P}'); sh(f'am start -n {P}/.MainActivity'); time.sleep(6)
tap('Налаштування',False); tap('Перевірити оновлення'); time.sleep(4); shot('settings-update'); tap('Оновити',starts=True); time.sleep(25); shot('silent')
print('VER silent',ver())
print('ATTACK old key only',adb('install','-r','attack.apk')[-160:]); print('VER end',ver())
print('CRASH',sh('logcat -d -b crash')[-3000:]); print('LOGCAT',sh("logcat -d | grep -E 'WhenThen|signatures|INSTALL_FAILED' | tail -8"))
