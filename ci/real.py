import subprocess,time,re,os,json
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
def tap(*texts,scroll=False,tries=8):
    for i in range(tries):
        for t,d,a,b,c,e in nodes():
            if any(x==d or t.startswith(x) for x in texts if x): sh(f'input tap {(int(a)+int(c))//2} {(int(b)+int(e))//2}'); time.sleep(2); print('tap',t or d); return True
        if not scroll: break
        sh('input swipe 500 1600 500 700 300'); time.sleep(1)
    print('NOT FOUND',texts); return False
def ver(): return re.findall(r'versionCode=(\d+)|versionName=(\S+)',sh(f'dumpsys package {P}'))[:2]
def texts(): return [t for t,*_ in nodes() if t]
def wait(code):
    for i in range(30):
        if ver() and ver()[0][0]==code: return i*3
        time.sleep(3)
        for t in ('Update','Оновити','Install'):
            pass
    return None
print('ABI',sh('getprop ro.product.cpu.abilist')); adb('root'); time.sleep(5); adb('wait-for-device'); sh('settings put global hide_error_dialogs 1'); time.sleep(45)
for x in ('Wait',): tap(x)
def run(apk,label,ui):
    print('=====',label); adb('uninstall',P); print('INSTALL',adb('install','-g',apk)[-120:],ver())
    sh(f'am start -n {P}/.MainActivity'); time.sleep(8); tap('Нове правило','New rule'); time.sleep(1)
    for t,d,a,b,c,e in nodes():
        if t=='Назва': sh(f'input tap {(int(a)+int(c))//2} {(int(b)+int(e))//2+30}'); break
    sh('input keyevent 4'); sh('input keyevent 4'); time.sleep(1); tap('Вийти','Leave')
    sh(f"touch /data/data/{P}/files/marker"); sh(f'am force-stop {P}'); sh(f'am start -n {P}/.MainActivity'); time.sleep(10); shot(label+'-home'); print('HOME',texts()[:6])
    if ui=='settings':
        tap('Налаштування','Settings'); tap('Перевірити оновлення','Check for updates','Оновити','Update ',scroll=True); time.sleep(6); shot(label+'-settings')
    tap('Оновити ·','Update ·',scroll=True); shot(label+'-permission'); print('AFTER TAP',texts()[:4])
    for t,d,a,b,c,e in nodes():
        if t.startswith('Allow from'): sh(f'input tap {(int(a)+int(c))//2} {(int(b)+int(e))//2}'); break
    time.sleep(3); print('PERM',sh(f'appops get {P} REQUEST_INSTALL_PACKAGES'),'PID',sh(f'pidof {P}')); shot(label+'-allowed')
    sh('input keyevent 4'); time.sleep(3)
    if 'whenthen' not in sh('dumpsys activity activities | grep -i topResumed'): sh(f'am start -n {P}/.MainActivity'); print('REOPENED')
    time.sleep(3); shot(label+'-back'); print('BACK',ver(),texts()[:4])
    if ui!='auto':
        if not tap('Оновити ·','Update ·'): tap('Налаштування','Settings'); tap('Перевірити оновлення','Check for updates',scroll=True); time.sleep(6); tap('Оновити ·','Update ·',scroll=True)
    for i in range(12):
        time.sleep(5); t=texts(); v=ver()
        if i<3: shot(label+f'-run{i}'); print('RUN',v,t[:4])
        if v and v[0][0]>='39' and len(v[0][0])>1: break
        for x in ('Update','Оновити'):
            if x in t and 'Do you want' in ' '.join(t): tap(x); print('CONFIRM DIALOG')
    print('RESULT',label,ver(),'MARKER',sh(f'ls /data/data/{P}/files/marker'))
    sh(f'am start -n {P}/.MainActivity'); time.sleep(6); shot(label+'-new'); print('NEW',texts()[:6])
run('v06.apk','0.6.2','settings'); run('v071.apk','0.7.1','settings'); run('v1.apk','new','auto')
print('CRASH',sh('logcat -d -b crash')[-2500:]); print('LOGCAT',sh("logcat -d -s WhenThen | tail -25"))
