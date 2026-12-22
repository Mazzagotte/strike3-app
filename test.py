import subprocess as sp, time, re, os
P='dev.mazzagotte.strike3'
def sh(c,**k): return sp.run(c,shell=True,capture_output=True,**k).stdout
def adb(c): return sh('adb '+c).decode(errors='ignore')
n=0
def shot(name):
    global n; n+=1
    open(f'out/{n:02d}-{name}.png','wb').write(sh('adb exec-out screencap -p'))
def tap(text,wait=2.5,last=False):
    for _ in range(4):
        adb('shell uiautomator dump /sdcard/u.xml'); x=adb('shell cat /sdcard/u.xml')
        m=re.findall(r'(?:text|content-desc)="%s"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%re.escape(text),x)
        if m:
            a,b,c,d=map(int,m[-1 if last else 0]); adb(f'shell input tap {(a+c)//2} {(b+d)//2}'); time.sleep(wait); print('tap',text); return True
        time.sleep(1.5)
    print('NOT FOUND',text); return False
def start(w=14): adb(f'shell am start -W -n {P}/.MainActivity'); time.sleep(w)
adb('install app/build/outputs/apk/debug/app-debug.apk'); start(12); adb(f'shell am force-stop {P}')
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
adb('logcat -c'); start(18); shot('collection')
adb('emu sensor set acceleration 3:9:2'); time.sleep(3); shot('tilted')
tap('1/1'); shot('filter'); tap('1/1'); 
tap('Add',4); shot('add'); tap('Close')
tap('Value'); shot('value'); tap('Stats'); shot('stats'); tap('Cards')
tap('Sample Slugger',4); shot('card'); tap('Put in the display case')
adb('shell input swipe 500 1800 500 700 400'); time.sleep(2); shot('card-lower')
tap('Back'); 
for nme in ('Sample Captain','Sample Prospect'):
    tap(nme,3); tap('Put in the display case'); tap('Back')
tap('Display case',4); shot('case'); tap('Show them off',5); shot('showcase'); adb('shell input keyevent BACK'); time.sleep(1); tap('Back')
tap('Chase list'); shot('chase-empty'); tap('Add a card to chase'); shot('chase-add')
tap('Player',1); adb('shell input text "Sample%sLefty"'); time.sleep(1); adb('shell input keyevent BACK'); time.sleep(1); tap('Save'); shot('chase-found'); tap('Back')
tap('Settings'); shot('settings'); tap('Back')
tap('Sample Slugger',4)
tap('Spin Reel',5); shot('reel-working')
for _ in range(60):
    time.sleep(5); v=adb("shell ls '/sdcard/Movies/Strike\\ III'") 
    if '.mp4' in v and 'pending' not in v and not v.startswith('.'): break
time.sleep(4); shot('reel-shared'); print(adb("shell ls -la /sdcard/Movies/Strike\\ III"))
f=[l for l in adb("shell ls -a /sdcard/Movies/Strike\\ III").split('\n') if '.mp4' in l]
if f: open('out/reel.mp4','wb').write(sh(f"adb exec-out 'cat \"/sdcard/Movies/Strike III/{f[0].strip()}\"'"))
open('out/crash.txt','w').write(adb('logcat -d -s AndroidRuntime:E'))
