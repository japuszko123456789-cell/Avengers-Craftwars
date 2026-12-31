set -x
mkdir -p shots run run-server
true > rcon.log
echo eula=true > run-server/eula.txt
printf 'online-mode=false\nenable-rcon=true\nrcon.password=test\nrcon.port=25575\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\ndifficulty=easy\nview-distance=4\n' > run-server/server.properties
printf 'onboardAccessibility:false\npauseOnLostFocus:false\nguiScale:4\nrenderDistance:4\ntutorialStep:none\nskipMultiplayerWarning:true\nsoundCategory_master:0.0\nmaxFps:30\n' > run/options.txt
r() { python3 ci/rcon.py "$@" | tee -a rcon.log; }
shot() { import -window root -resize 1280x720 shots/$1.png; }
tap() { xdotool keydown $1; sleep 0.3; xdotool keyup $1; }
click() { xdotool mousedown $1; sleep 0.3; xdotool mouseup $1; }

gradle runServer --no-daemon > server.log 2>&1 &
for i in $(seq 120); do grep -q 'RCON running' server.log && break; sleep 5; done
gradle runClient > client.log 2>&1 &
for i in $(seq 120); do grep -q 'Dev joined the game' server.log && break; sleep 5; done
sleep 40
W=$(xdotool search --name 'Minecraft' | tail -1); xdotool windowfocus $W; xdotool mousemove 960 540; sleep 1
r "gamerule doDaylightCycle false" "gamerule doMobSpawning false" "gamerule mobGriefing false" "time set noon" "weather clear" "kill @e[type=!player]"
r "forceload add 1184 -16 1216 48" ; sleep 3
r "fill 1196 -60 7 1196 -55 7 minecraft:gold_block" "fill 1205 -60 7 1205 -55 7 minecraft:gold_block" "fill 1196 -54 7 1205 -54 7 minecraft:red_wool" "fill 1199 -60 14 1202 -57 17 minecraft:bricks" "fill 1192 -61 3 1195 -61 6 minecraft:water" "fill 1207 -60 12 1207 -56 12 minecraft:oak_log" "fill 1205 -56 10 1209 -55 14 minecraft:oak_leaves" "setblock 1199 -60 5 minecraft:poppy"
r "gamemode survival Dev" "tp Dev 0.5 -60 0.5 0 5" "effect give Dev minecraft:resistance 900 3 true" "effect give Dev minecraft:regeneration 900 3 true" "item replace entity Dev hotbar.0 with avengerscraftwars:doctorstrange_syringe"
sleep 4; click 3; sleep 2; r "item replace entity Dev hotbar.0 with minecraft:air"; tap m; sleep 4
shot 01_first_hand
tap F5; sleep 1; shot 02_back; tap F5; sleep 1; shot 03_front; tap F5; sleep 0.5
tap h; sleep 1; shot 04_menu; tap Escape; sleep 1
tap v; sleep 0.8; shot 05_shield_first; tap F5; tap F5; sleep 0.5; shot 06_shield_front; tap F5; sleep 6
r "summon husk 0.5 -60 6"; sleep 0.3; tap g; sleep 0.5; shot 07_bands_throw; sleep 1
r "data get entity @e[type=husk,limit=1] Pos" "data get entity @e[type=husk,limit=1] Health"; shot 08_bands; sleep 2
r "data get entity @e[type=husk,limit=1] Pos"; tap F5; sleep 0.6; shot 09_bands_back; tap F5; tap F5; sleep 8
r "data get entity @e[type=husk,limit=1] Pos" "data get entity @e[type=husk,limit=1] Health" "kill @e[type=!player]"
sleep 2; r "tp Dev 0.5 -60 0.5 0 12" "summon husk 0.5 -60 2.6" "summon husk -3 -60 8" "summon zombie 4 -60 7 {IsBaby:0b}" "summon arrow 1.5 -58 9 {Motion:[0.0,0.1,-0.5]}"
tap r; sleep 1; r "data get entity @e[type=husk,limit=1,sort=furthest] Pos" "data get entity @e[type=arrow,limit=1] Pos" "data get entity @e[type=husk,limit=1,sort=nearest] Health"
shot 10_time_first; click 1; sleep 0.8; click 1; sleep 0.3
r "data get entity @e[type=husk,limit=1,sort=nearest] Health" "data get entity @e[type=husk,limit=1,sort=furthest] Pos" "data get entity @e[type=arrow,limit=1] Pos" "data get entity Dev Health"
tap F5; sleep 0.5; shot 10b_time_back; tap F5; tap F5; sleep 7
r "data get entity @e[type=husk,limit=1,sort=furthest] Pos"
r "kill @e[type=!player]"; sleep 2; r "tp Dev 0.5 -60 0.5 0 3"; sleep 1
cat > /tmp/win.py <<'PY'
import subprocess, sys, time, re
log = open('client.log', errors='replace'); log.seek(0, 2)
def wait(word, limit=8):
    end = time.time() + limit; buf = ''
    while time.time() < end:
        part = log.readline()
        if not part: time.sleep(0.005); continue
        if word in part: return part.strip()
    return None
subprocess.run(['xdotool', 'keydown', 'z']); time.sleep(0.15); subprocess.run(['xdotool', 'keyup', 'z'])
line = wait('MINIGAME')
keys = line.split()[-1]; print('keys', keys)
at = time.time() + 1.72
for k in keys:
    time.sleep(max(0, at - time.time()))
    subprocess.run(['xdotool', 'keydown', k]); pressed = time.time(); time.sleep(0.04); subprocess.run(['xdotool', 'keyup', k])
    print('sent', k, wait('PRESS', 1))
    n = keys.index(k)
    if n == 0: subprocess.run('import -window root -resize 1280x720 shots/11_hit1.png', shell=True)
    if n == 1:
        time.sleep(0.6); subprocess.run('import -window root -resize 1280x720 shots/12_ring2.png', shell=True)
    if n == 2:
        time.sleep(0.6); subprocess.run('import -window root -resize 1280x720 shots/13_ring3.png', shell=True)
    at = pressed + 1.75
PY
python3 /tmp/win.py | tee -a rcon.log; sleep 1.5
shot 14_portal; r "data get entity Dev Pos"
r "tp Dev -0.9 -60 0.7 -30 3"; sleep 0.8; shot 15_portal_angle
tap F5; sleep 0.6; shot 16_portal_behind; tap F5; tap F5; sleep 0.3
r "tp Dev 0.5 -60 0.5 0 3"; xdotool keydown w; sleep 1.2; xdotool keyup w; sleep 8; shot 17_arrived; r "data get entity Dev Pos" "data get entity Dev Health"
r "stop"; sleep 10
pkill -9 java
ls -l client.log server.log > sizes.txt
for f in client.log server.log; do
  cut -c1-220 $f | sed 's/^\[[0-9:]*\]//' | head -n 300000 | sort | uniq -c | sort -rn | head -40 >> top.txt
  { head -n 2500 $f; echo ......; tail -n 1500 $f; } | cut -c1-400 > $f.cut; mv $f.cut $f
done
true
