import subprocess as sp, time, re, os
P='dev.mazzagotte.strike3'
def sh(c,**k):
    try: return sp.run(c,shell=True,capture_output=True,timeout=60,**k).stdout
    except sp.TimeoutExpired: print('TIMEOUT',c[:60],flush=True); return b''
def adb(c): return sh('adb '+c).decode(errors='ignore')
n=0
def shot(name):
    global n; n+=1
    open(f'out/{n:02d}-{name}.png','wb').write(sh('adb exec-out screencap -p'))
def tap(text,wait=2.5,last=False):
    for _ in range(4):
        adb('shell uiautomator dump /sdcard/u.xml'); x=adb('shell cat /sdcard/u.xml')
        m=re.findall(r'(?:text|content-desc)=" *%s"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%re.escape(text),x)
        if m:
            a,b,c,d=map(int,m[-1 if last else 0]); adb(f'shell input tap {(a+c)//2} {(b+d)//2}'); time.sleep(wait); print('tap',text); return True
        time.sleep(1.5)
    print('NOT FOUND',text); return False
def start(w=14): adb(f'shell am start -W -n {P}/.MainActivity'); time.sleep(w)
print(adb('install app/build/outputs/apk/debug/app-debug.apk')); start(12); adb(f'shell am force-stop {P}')
cols=['#1f3a63','#3f2a5e','#16505c','#6a2230','#2b5a34','#7a5a16']
adb(f'shell run-as {P} mkdir -p files/sources')
R=['r0','r1','r2','r3','s4','s9']
names=['AARON JUDGE','AARON JUDGE','AARON JUDGE','AARON JUDGE','SAMPLE CAPTAIN','SAMPLE LEFTY']
for i,r in enumerate(R):
    sh(f"convert testdata/{r}.jpg -resize 1000x1000 -rotate {[0,4,0,0,90,0][i]} f{i}.jpg; convert testdata/s{20+i}.jpg -resize 1000x1000 b{i}.jpg")
    for s_ in ('f','b'):
        sh(f"adb push {s_}{i}.jpg /data/local/tmp/; adb shell 'cat /data/local/tmp/{s_}{i}.jpg | run-as {P} sh -c \"cat > files/sources/{s_}{i}.jpg\"'")
for e in ('','-wal','-shm'):
    d=sh(f'adb exec-out run-as {P} cat databases/strike3.db{e}'); 
    if e=='' or len(d)>100: open('s.db'+e,'wb').write(d)
D=f'/data/user/0/{P}/files/sources/'
rows=[('Sample Slugger','2024','Topps Chrome','Superfractor','1/1','US325',1,0,'1200'),('Sample Captain','2025','Topps Cosmic Chrome','','/99','CC12',0,0,'640'),('Sample Prospect','2025','Bowman Chrome','Blue Refractor','/150','BCP-139',1,1,'85'),('Sample Slugger','2025','Bowman Sterling','','/50','',0,0,'415'),('Sample Lefty','2023','Topps','','','287',0,1,''),('Sample Prospect','2024','Bowman Draft','Gold','/50','BD-118',1,1,'140')]
for i,(pl,y,s,pa,se,num,a,r,v) in enumerate(rows):
    sp.run(['sqlite3','s.db',f"INSERT INTO cards(player,year,setName,parallel,serial,team,isAuto,isRookie,isPatch,dateAcquired,pricePaid,posted,notes,createdAt,sourcePath,backPath,currentValue,needsReview,cardNumber,scanText,frontPrint,backPrint,printKey,unsureFields) VALUES('{pl}','{y}','{s}','{pa}','{se}','Yankees',{a},{r},0,'','',0,'',{1700000000000-i*1000},'{D}f{i}.jpg','{D}b{i}.jpg','{v}',0,'{num}','','','','','');"])
sh('sqlite3 s.db "PRAGMA wal_checkpoint(TRUNCATE);"')
sh(f"adb push s.db /data/local/tmp/; adb shell 'cat /data/local/tmp/s.db | run-as {P} sh -c \"cat > databases/strike3.db; rm -f databases/strike3.db-wal databases/strike3.db-shm\"'")

def back(w=2): adb('shell input keyevent BACK'); time.sleep(w)
def errs(name):
    l=adb('logcat -d'); keep=[x for x in l.split('\n') if re.search(r'FATAL|AndroidRuntime|NoSuchMethod|ClassNotFound|NoClassDef|VerifyError|MlKit|mlkit|DynamiteModule|SQLite.*rror',x)]
    open(f'out/{name}-log.txt','w').write('\n'.join(keep)[-40000:]); adb('logcat -c')
def texts():
    adb('shell uiautomator dump /sdcard/u.xml'); return [t for t in re.findall(r'text="([^"]+)"',adb('shell cat /sdcard/u.xml')) if t.strip()]

adb('logcat -c'); start(16); shot('before')

tap('Sample Slugger',4); adb('shell input swipe 540 1500 540 1200 400'); tap('Straighten or crop',4); shot('open')
adb('shell input swipe 108 428 330 760 900'); time.sleep(1); shot('corner-tl')
adb('shell input swipe 985 1680 800 1500 900'); time.sleep(1); shot('corner-br')
adb('shell input swipe 560 1100 660 1000 700'); time.sleep(1); shot('move')
tap('Turn right',2); shot('crop-turned'); tap('Turn left',2); tap('Save',4); shot('saved')
tap('Straighten or crop',4); shot('reopened'); tap('Reset',2); tap('Save',4); shot('reset-saved'); errs('app')
adb('logcat -d'); keep=[x for x in l.split('\n') if re.search(r'FATAL|AndroidRuntime|NoSuchMethod|ClassNotFound|NoClassDef|VerifyError|MlKit|mlkit|DynamiteModule|SQLite.*rror',x)]
    open(f'out/{name}-log.txt','w').write('\n'.join(keep)[-40000:]); adb('logcat -c')
def texts():
    adb('shell uiautomator dump /sdcard/u.xml'); return [t for t in re.findall(r'text="([^"]+)"',adb('shell cat /sdcard/u.xml')) if t.strip()]

adb('logcat -c'); start(16); shot('before')
tap('Settings',4); tap('Check my photos',8); shot('checking')
for _ in range(25):
    time.sleep(6); t=texts()
    if not any('Checking' in x for x in t): break
shot('found'); print('FOUND',t)
adb('shell input swipe 540 1700 540 600 500'); time.sleep(2); shot('found2'); adb('shell input swipe 540 1700 540 600 500'); time.sleep(2); shot('found3')
x=[v for v in texts() if v.strip().startswith('Fix ')]; print('BTN',x)
if x: tap(x[0].strip(),8)
shot('fixed'); print('AFTERFIX',texts()[:6]); back(); back(); time.sleep(2); shot('after')
tap('Sample Slugger',4); adb('shell input swipe 540 1500 540 1200 400'); tap('Straighten or crop',4); shot('adjust'); tap('Turn right',2); shot('adjust-turned')
adb('shell input swipe 300 600 420 760 400'); time.sleep(1); tap('Auto',12); shot('adjust-auto'); tap('Reset',2); shot('adjust-reset'); tap('Turn left',2); tap('Save',4); shot('saved'); errs('app')
adb('logcat -d'); 
