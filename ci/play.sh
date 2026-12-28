set -x
mkdir -p shots run run-server
echo eula=true > run-server/eula.txt
printf 'online-mode=false\nenable-rcon=true\nrcon.password=test\nrcon.port=25575\nlevel-type=minecraft\\:flat\nspawn-protection=0\ndifficulty=easy\nspawn-monsters=false\nspawn-animals=false\nview-distance=4\n' > run-server/server.properties
printf 'onboardAccessibility:false\npauseOnLostFocus:false\nguiScale:4\nrenderDistance:4\ntutorialStep:none\nskipMultiplayerWarning:true\nsoundCategory_master:0.0\nmaxFps:30\n' > run/options.txt
r() { python3 ci/rcon.py "$@"; }
shot() { import -window root -resize 1280x720 shots/$1.png; }
tap() { xdotool keydown $1; sleep 0.3; xdotool keyup $1; }
click() { xdotool mousedown $1; sleep 0.3; xdotool mouseup $1; }

gradle runServer --no-daemon > server.log 2>&1 &
for i in $(seq 120); do grep -q 'RCON running' server.log && break; sleep 5; done
gradle runClient > client.log 2>&1 &
for i in $(seq 120); do grep -q 'Dev joined the game' server.log && break; sleep 5; done
sleep 40
W=$(xdotool search --name 'Minecraft' | tail -1); xdotool windowfocus $W; xdotool mousemove 960 540; sleep 1
r "gamerule doDaylightCycle false" "time set noon" "weather clear" "gamemode creative Dev" \
  "tp Dev 0.5 -60 0.5 0 0" "item replace entity Dev hotbar.0 with avengerscraftwars:spider_syringe"
sleep 3; click 3; sleep 3; shot 01_powers_suit_off
tap m; sleep 3; shot 02_suit_on
tap F5; sleep 2; shot 03_third_person_back; tap F5; tap F5
r "gamemode survival Dev" "fill -6 -48 -4 6 -48 40 minecraft:stone"
r "tp Dev 0.5 -60 0.5 0 -40"; sleep 3; tap F5; sleep 1
xdotool keydown r; sleep 0.7; shot 04_swing_third; xdotool keyup r; tap F5; tap F5; sleep 3
r "tp Dev 0.5 -60 0.5 0 -40"; sleep 2; xdotool keydown r; sleep 0.7; shot 05_swing_first; xdotool keyup r; sleep 4
r "fill -6 -48 -4 6 -48 40 minecraft:air" "gamemode creative Dev" "kill @e[type=!player]"
r "tp Dev 0.5 -60 0.5 0 12" "summon minecraft:villager 0.5 -60 5.5 {NoAI:1b,Rotation:[180f,0f]}"
sleep 4; tap z; sleep 1; shot 06_cocoon_firing; sleep 4; shot 07_cocooned
tap g; sleep 0.6; shot 08_web_burst; sleep 3
r "kill @e[type=!player]" "fill -4 -60 6 -4 -57 6 minecraft:stone" "fill 4 -60 6 4 -57 6 minecraft:stone"
r "tp Dev 0.5 -60 0.5 facing -3.5 -59 6.5"; sleep 3; tap v; sleep 2; shot 09_web_one_end
r "tp Dev 0.5 -60 0.5 facing 4.5 -59 6.5"; sleep 2; tap v; sleep 1
r "tp Dev 0.5 -60 0.5 0 5"; sleep 4; shot 10_barrier
tap h; sleep 3; shot 11_menu; tap Escape; sleep 1
tap n; sleep 3; shot 12_mask_off
r "kill @e[type=!player]" "tp Dev 20.5 -60 0.5 0 15" "summon minecraft:villager 20.5 -60 3.5 {NoAI:1b,Rotation:[180f,0f]}"
r "kill @e[type=item]"; sleep 62; r "tp Dev 20.5 -60 0.5 facing entity @e[type=villager,limit=1] eyes"; sleep 2; tap z; sleep 5; shot 13_villager
r "kill @e[type=!player]" "tp Dev 20.5 -60 0.5 0 15" "summon minecraft:zombie 20.5 -60 3.5 {NoAI:1b,Rotation:[180f,0f]}"
r "kill @e[type=item]"; sleep 62; r "tp Dev 20.5 -60 0.5 facing entity @e[type=zombie,limit=1] eyes"; sleep 2; tap z; sleep 5; shot 14_zombie
r "kill @e[type=!player]" "tp Dev 20.5 -60 0.5 0 15" "summon minecraft:pig 20.5 -60 3.5 {NoAI:1b,Rotation:[180f,0f]}"
r "kill @e[type=item]"; sleep 62; r "tp Dev 20.5 -60 0.5 facing entity @e[type=pig,limit=1] eyes"; sleep 2; tap z; sleep 5; shot 15_pig
r "kill @e[type=!player]" "tp Dev 20.5 -60 0.5 0 15" "summon minecraft:spider 20.5 -60 3.5 {NoAI:1b,Rotation:[180f,0f]}"
r "kill @e[type=item]"; sleep 62; r "tp Dev 20.5 -60 0.5 facing entity @e[type=spider,limit=1] eyes"; sleep 2; tap z; sleep 5; shot 16_spider
r "stop"; sleep 10
pkill -f GradleStart; pkill java; true
