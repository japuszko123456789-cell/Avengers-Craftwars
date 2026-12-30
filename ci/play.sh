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
r "gamerule doDaylightCycle false" "gamerule doMobSpawning false" "time set noon" "weather clear" "kill @e[type=!player]" "craftwars list"
r "gamemode creative Dev" "tp Dev 0.5 -60 0.5 0 5"
tap k; sleep 1.5; shot 01_select; tap Escape; sleep 0.5
husk() { r "kill @e[type=!player]"; sleep 0.5; r "tp Dev 0.5 -60 0.5 0 8" "summon husk 0.5 -60 $1 {NoAI:1b,Health:200f,Attributes:[{Name:\"generic.max_health\",Base:200}]}"; sleep 1; }
hp() { r "data get entity @e[type=husk,limit=1] Health"; }
for c in doctor_strange thor captain_america hulk doctor_doom; do
  r "gamemode survival Dev" "effect give Dev minecraft:resistance 600 4 true" "execute as Dev run craftwars character avengerscraftwars:$c" "tp Dev 0.5 -60 0.5 0 8"; sleep 2
  r "data get entity Dev Health"
  tap F5; sleep 1; shot ${c}_back; tap F5; sleep 1; shot ${c}_front; tap F5; sleep 0.5
  for k in r v g z; do
    husk 4; [ $k = r ] && husk 3
    tap $k; sleep 0.5; shot ${c}_${k}; sleep 2.5; hp; r "data get entity Dev Pos" "data get entity Dev abilities.flying"
    case $c$k in doctor_strangr|doctor_stranger|thorr|doctor_doomr) sleep 1; tap r; sleep 1;; esac
  done
  tap F5; tap F5; sleep 1; tap r; sleep 0.5; shot ${c}_front_move; sleep 2; tap F5
done
r "execute as Dev run craftwars character none" "data get entity Dev Health" "data get entity Dev Inventory"
for b in doctor_strange thor doctor_doom; do
  r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 0" "effect give Dev minecraft:resistance 600 4 true" "effect give Dev minecraft:regeneration 600 3 true"
  r "execute as Dev at @s run craftwars boss avengerscraftwars:$b duel"; sleep 3; shot boss_${b}_1
  r "data merge entity @e[type=avengerscraftwars:character,limit=1] {Health:40f}"; sleep 4; shot boss_${b}_2; sleep 5; shot boss_${b}_3; sleep 6; shot boss_${b}_4
  r "data get entity Dev Health"; r "kill @e[type=avengerscraftwars:character]"; sleep 3
done
r "stop"; sleep 10
pkill java; true
