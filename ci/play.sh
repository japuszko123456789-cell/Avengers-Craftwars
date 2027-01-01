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
r "gamerule doDaylightCycle false" "gamerule doMobSpawning false" "time set noon" "weather clear" "kill @e[type=!player]"
r "gamemode survival Dev" "tp Dev 0.5 -60 0.5 0 5" "item replace entity Dev hotbar.0 with avengerscraftwars:hulk_syringe"; sleep 2; click 3; sleep 2
r "item replace entity Dev hotbar.0 with minecraft:air" "kill @e[type=!player]"
r "damage Dev 9 minecraft:generic"; sleep 0.7; r "damage Dev 9 minecraft:generic"; sleep 0.7; r "effect give Dev minecraft:instant_health 1 3"; sleep 0.7; r "damage Dev 3 minecraft:generic"; sleep 4
r "kill @e[type=!player]" "effect give Dev minecraft:instant_health 1 3"
r "item replace entity Dev hotbar.0 with minecraft:diamond_sword"; tap F5; sleep 0.4; tap F5; sleep 0.5; tap F1; sleep 0.5
n=1; for yaw in 0 45 90 -45 -90 180; do r "tp Dev 0.5 -60 0.5 $yaw 0"; sleep 0.4; r "tp Dev 0.5 -60 0.5 $yaw 25"; sleep 1.5; shot 0${n}_sword; n=$((n+1)); done
r "stop"; sleep 10
pkill -9 java
ls -l client.log server.log > sizes.txt
for f in client.log server.log; do
  cut -c1-220 $f | sed 's/^\[[0-9:]*\]//' | head -n 300000 | sort | uniq -c | sort -rn | head -40 >> top.txt
  { head -n 2500 $f; echo ......; tail -n 1500 $f; } | cut -c1-400 > $f.cut; mv $f.cut $f
done
true
