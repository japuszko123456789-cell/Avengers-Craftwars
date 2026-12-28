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
r "gamerule doDaylightCycle false" "gamerule doMobSpawning false" "time set noon" "weather clear" "gamemode creative Dev" \
  "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 0" "item replace entity Dev hotbar.0 with avengerscraftwars:spider_syringe"
sleep 3; click 3; sleep 3; tap m; sleep 2
r "item replace entity Dev hotbar.0 with minecraft:diamond_sword{Enchantments:[{id:sharpness,lvl:1}]}" "item replace entity Dev weapon.offhand with minecraft:shield"
r "gamemode survival Dev" "fill -6 -48 -4 6 -48 40 minecraft:stone" "tp Dev 0.5 -60 0.5 0 -40"; sleep 3; shot 01_holding_items
tap F5; tap F5; sleep 1; xdotool keydown r; sleep 0.8; shot 02_swing_front; xdotool keyup r; sleep 4
tap F5; r "tp Dev 0.5 -60 0.5 0 -40"; sleep 2; xdotool keydown r; sleep 0.8; shot 03_swing_first; xdotool keyup r; sleep 4

r "fill -6 -48 -4 6 -48 40 minecraft:air" "gamemode creative Dev" "item replace entity Dev weapon.offhand with minecraft:air" "item replace entity Dev hotbar.0 with minecraft:air"
r "fill -4 -60 6 -4 -57 6 minecraft:stone" "fill 4 -60 6 4 -57 6 minecraft:stone"
r "tp Dev 0.5 -60 0.5 facing -3.5 -59 6.5"; sleep 3; tap v; sleep 2
r "tp Dev 0.5 -60 0.5 facing 4.5 -59 6.5"; sleep 2; tap v; sleep 2
r "tp Dev 0.5 -60 3.5 0 0"; sleep 3; shot 04_wall
for i in 1 2 3; do click 1; sleep 1; done; shot 05_wall_3_punches
click 1; sleep 1; click 1; sleep 2; shot 06_wall_broken
r "fill -4 -60 6 4 -57 6 minecraft:air"

mob() { r "kill @e[type=!player]"; r "tp Dev 0.5 -60 0.5 0 8" "summon $2 0.5 -60 3.5 {NoAI:1b,Rotation:[180f,0f]$3}"; sleep 3; shot ${1}_before; tap z; sleep 5; shot ${1}_webbed; sleep 58; }
mob 07_witch minecraft:witch ""
mob 08_farmer minecraft:villager ",VillagerData:{profession:\"minecraft:farmer\",level:2,type:\"minecraft:plains\"}"
mob 09_desert minecraft:villager ",VillagerData:{profession:\"minecraft:librarian\",level:2,type:\"minecraft:desert\"}"

r "kill @e[type=!player]"; tap h; sleep 3; shot 10_menu
xdotool mousemove 1160 908; sleep 1; click 1; sleep 2; shot 11_settings
xdotool mousemove 960 444; sleep 1; click 1; sleep 2; shot 12_roll_on
r "stop"; sleep 10
python3 ci/sounds.py | tee sounds.log
pkill java; true
