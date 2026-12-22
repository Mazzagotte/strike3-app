import subprocess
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
    sh(f"convert testdata/{r}.jpg -resize 1000x1000! -resize 720x1000! -background '#141416' -gravity center -extent 900x1200 -virtual-pixel edge -distort Perspective '90,100 90,100  810,100 830,130  810,1100 770,1110  90,1100 130,1095' -rotate {[0,3,0,90,0,0][i]} f{i}.jpg; convert testdata/s{20+i}.jpg -resize 1000x1000 b{i}.jpg")
    for s_ in ('f','b'):
        sh(f"adb push {s_}{i}.jpg /data/local/tmp/; adb shell 'cat /data/local/tmp/{s_}{i}.jpg | run-as {P} sh -c \"cat > files/sources/{s_}{i}.jpg\"'")
for e in ('','-wal','-shm'):
    d=sh(f'adb exec-out run-as {P} cat databases/strike3.db{e}'); 
    if e=='' or len(d)>100: open('s.db'+e,'wb').write(d)
D=f'/data/user/0/{P}/files/sources/'
rows=[('Sample Slugger','2024','Topps Chrome','Superfractor','1/1','US325',1,0,'1200'),('Sample Captain','2025','Topps Cosmic Chrome','','/99','CC12',0,0,'640'),('Sample Prospect','2025','Bowman Chrome','Blue Refractor','/150','BCP-139',1,1,'85'),('Sample Slugger','2025','Bowman Sterling','','/50','',0,0,'415'),('Sample Lefty','2023','Topps','','','287',0,1,''),('Sample Prospect','2024','Bowman Draft','Gold','/50','BD-118',1,1,'140')]
for i,(pl,y,s,pa,se,num,a,r,v) in enumerate(rows):
    sp.run(['sqlite3','s.db',f"INSERT INTO cards(player,year,setName,parallel,serial,team,isAuto,isRookie,isPatch,dateAcquired,pricePaid,posted,notes,createdAt,sourcePath,backPath,currentValue,needsReview,cardNumber,scanText,frontPrint,backPrint,printKey,unsureFields) VALUES('{pl}','{y}','{s}','{pa}','{se}','Yankees',{a},{r},0,'','',0,'',{1700000000000-i*1000},'{D}f{i}.jpg','{D}b{i}.jpg','{v}',0,'{num}','','','','','');"])
sp.run(['sqlite3','s.db',"UPDATE cards SET postUri='content://media/external/images/media/99999',editParams='{}' WHERE sourcePath LIKE '%f0.jpg'"])
sh('sqlite3 s.db "PRAGMA wal_checkpoint(TRUNCATE);"')
sh(f"adb push s.db /data/local/tmp/; adb shell 'cat /data/local/tmp/s.db | run-as {P} sh -c \"cat > databases/strike3.db; rm -f databases/strike3.db-wal databases/strike3.db-shm\"'")

def back(w=2): adb('shell input keyevent BACK'); time.sleep(w)
def errs(name):
    l=adb('logcat -d'); keep=[x for x in l.split('\n') if re.search(r'FATAL|AndroidRuntime|NoSuchMethod|ClassNotFound|NoClassDef|VerifyError|MlKit|mlkit|DynamiteModule|SQLite.*rror',x)]
    open(f'out/{name}-log.txt','w').write('\n'.join(keep)[-40000:]); adb('logcat -c')
def texts():
    adb('shell uiautomator dump /sdcard/u.xml'); return [t for t in re.findall(r'text="([^"]+)"',adb('shell cat /sdcard/u.xml')) if t.strip()]

adb('logcat -c'); adb('shell settings put global hide_error_dialogs 1'); start(16)
if any('responding' in x for x in texts()): tap('Wait',5)
shot('before')
adb('shell cmd overlay enable com.android.internal.systemui.navbar.threebutton'); time.sleep(6)
adb(f'shell pm grant {P} android.permission.CAMERA')
sh("adb push f3.jpg /sdcard/Pictures/newcard.jpg; adb shell content call --uri content://media --method scan_volume --arg external_primary"); time.sleep(3)
def pick():
    global GAL
    for g in ('Gallery','Choose from gallery','Pick from gallery','From gallery','Photos'):
        if any(g.lower()==x.strip().lower() for x in seen): tap(g,5); return
    adb('shell uiautomator dump /sdcard/u.xml'); x=adb('shell cat /sdcard/u.xml'); print('DESC',re.findall(r'content-desc="([^"]+)"',x)); 
    for g in re.findall(r'content-desc="([^"]+)"',x):
        if 'gallery' in g.lower() or 'photo' in g.lower() and 'take' not in g.lower(): tap(g,5); return
def choose():
    x=adb('shell uiautomator dump /sdcard/u.xml')+adb('shell cat /sdcard/u.xml'); m=re.findall(r'content-desc="(Photo taken[^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x); print('PHOTOS',len(m),m[:1])
    if m: a,b,c,d=map(int,m[0][1:]); adb(f'shell input tap {(a+c)//2} {(b+d)//2}'); time.sleep(3)
    for w in ('Done','Add'):
        if w in texts(): tap(w,2); break
    time.sleep(12)
tap('Sample Slugger',4); shot('card'); adb('shell input swipe 540 1700 540 900 500'); time.sleep(2); tap('Spin Reel',5); shot('video'); adb('shell input swipe 800 1000 200 1000 200'); time.sleep(2); tap('Close',3); adb('shell input swipe 540 900 540 1900 300'); time.sleep(2); tap('Replace photo',6); shot('camera'); seen=texts(); print('SEEN',seen); pick(); shot('picker'); choose(); shot('compare'); print('DLG',texts())
tap('Keep old',3); shot('kept'); tap('Replace photo',6); seen=texts(); pick(); choose(); tap('Use new',8); shot('askpost'); print('ASK',texts()); tap('Update post',12); shot('updated')
tap('Post',4); shot('post'); tap('Back',3); shot('backside')
print('FILES',adb(f'shell run-as {P} ls files/sources')); errs('app')
