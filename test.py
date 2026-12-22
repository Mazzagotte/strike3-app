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
print(adb('install old.apk')); start(12); adb(f'shell am force-stop {P}')
cols=['#1f3a63','#3f2a5e','#16505c','#6a2230','#2b5a34','#7a5a16']
adb(f'shell run-as {P} mkdir -p files/sources')
for i,c in enumerate(cols):
    for s in ('f','b'):
        sh(f"convert -size 750x1050 gradient:'{c}'-'#8fb4d8' -fill '#dde' -draw 'rectangle 60,850 690,980' -fill black -pointsize 80 -gravity south -annotate +0+90 'SAMPLE {i+1}{s}' {s}{i}.jpg; adb push {s}{i}.jpg /data/local/tmp/; adb shell 'cat /data/local/tmp/{s}{i}.jpg | run-as {P} sh -c \"cat > files/sources/{s}{i}.jpg\"'")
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
sh("convert -size 750x1050 gradient:'#1f3a63'-'#dfe8f2' -fill white -draw 'rectangle 50,760 700,1000' -fill black -gravity south -pointsize 72 -annotate +0+190 'AARON JUDGE' -pointsize 46 -annotate +0+120 '2024 TOPPS CHROME' -annotate +0+60 '#US325  NEW YORK YANKEES' read.jpg")
adb('shell mkdir -p /sdcard/Pictures'); adb('push read.jpg /sdcard/Pictures/read.jpg'); adb('shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/read.jpg')
adb("shell content call --uri content://media --method scan_volume --arg external_primary")
def pick():
    tap('Gallery',5); adb('shell uiautomator dump /sdcard/u.xml'); x=adb('shell cat /sdcard/u.xml')
    m=re.findall(r'content-desc="(?:Photo taken|Photo)[^"]*"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
    print('photos in picker',len(m))
    if m:
        a,b,c,d=map(int,m[0]); adb(f'shell input tap {(a+c)//2} {(b+d)//2}'); time.sleep(4)
def features(v):
    print('=====',v,flush=True)
    adb(f'shell pm grant {P} android.permission.CAMERA'); adb('logcat -c')
    start(16); shot(v+'-collection'); print(texts()[:14])
    tap('Display case',4); shot(v+'-case'); back(); tap('Chase list',3); print(texts()); back()
    # camera
    tap('Got it?',9,last=True); shot(v+'-camera'); adb('shell input tap 540 2172'); time.sleep(20); shot(v+'-after-shot'); print(texts()); errs(v+'-camera')
    # reader, on a picture with clear print
    adb(f'shell am force-stop {P}'); start(14); tap('Got it?',7,last=True); pick()
    for _ in range(5):
        time.sleep(10); t=texts()
        if not any('ead' in x and '…' in x for x in t): break
    shot(v+'-reader'); print('READER',t); errs(v+'-reader')
    # cutout
    adb(f'shell am force-stop {P}'); start(14); tap('Sample Captain',4)
    adb('shell input swipe 500 1800 500 900 500'); time.sleep(2); tap('Make post',12); shot(v+'-post')
    if not tap('Auto cutout',25):
        adb('shell input swipe 500 1900 500 900 500'); time.sleep(2); tap('Auto cutout',25)
    shot(v+'-cutout'); print('CUTOUT',texts()); errs(v+'-cutout')
    # backup
    adb(f'shell am force-stop {P}'); start(14); tap('Settings',4)
    if not tap('Change Drive files',6): tap('Set up Drive backup',6)
    shot(v+'-picker'); tap('SAVE',6) or tap('Save',6); tap('SAVE',8) or tap('Save',8)
    shot(v+'-backup'); print('BACKUP',texts()[:8]); print(adb("shell ls -la /sdcard/Download /sdcard/Documents")); errs(v+'-backup')
# state that has to survive the update
adb('logcat -c'); start(16); tap('Sample Slugger',4); tap('Put in the display case'); back()
tap('Chase list'); tap('Add a card to chase'); tap('Player',2); adb('shell input text "Sample%sLefty"'); time.sleep(1); back(1); tap('Save'); back()
features('old')
adb(f'shell am force-stop {P}')
print('UPDATE',adb('install -r new.apk'))
features('new')
for f in adb('shell ls /sdcard/Download').split(): 
    if f.endswith('.json'): print(f, sh(f'adb exec-out cat /sdcard/Download/{f}').decode(errors='ignore')[:900])
