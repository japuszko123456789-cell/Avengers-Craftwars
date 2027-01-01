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
r "damage Dev 9 minecraft:generic"; sleep 0.7; r "damage Dev 9 minecraft:generic"; sleep 0.7; r "damage Dev 1 minecraft:generic"; sleep 0.7; r "damage Dev 3 minecraft:generic"; sleep 4
r "kill @e[type=!player]" "effect give Dev minecraft:instant_health 1 3"
r "item replace entity Dev hotbar.0 with minecraft:diamond_sword"; sleep 1; tap F5; sleep 0.4; tap F5; sleep 1; shot 01_hulk_sword
r "item replace entity Dev hotbar.0 with minecraft:crafting_table"; sleep 1.2; shot 02_hulk_block
r "item replace entity Dev hotbar.0 with minecraft:apple" "item replace entity Dev weapon.offhand with minecraft:torch"; sleep 1.2; shot 03_hulk_apple_torch
tap F5; sleep 1; r "item replace entity Dev hotbar.0 with minecraft:diamond_sword" "item replace entity Dev weapon.offhand with minecraft:air"; sleep 1; shot 04_first_person
tap F5; sleep 1; shot 05_hulk_back
# leap: refused in mid air, works from the ground
r "tp Dev 0.5 -50 0.5 0 -30"; sleep 0.25; tap r; sleep 0.2; shot 06_leap_air; sleep 3
r "tp Dev 0.5 -60 0.5 0 -30" "data get entity Dev Pos"; sleep 1; tap r; sleep 0.8; r "data get entity Dev Pos"; shot 07_leap_ground; sleep 4
r "tp Dev 0.5 -60 0.5 0 10" "kill @e[type=!player]" "summon husk 0.5 -60 4 {NoAI:1b,Health:40f,Attributes:[{Name:\"generic.max_health\",Base:40}]}"; sleep 1
tap g; sleep 2; r "data get entity @e[type=husk,limit=1] Health"; shot 08_smash_bar
# groot
r "kill @e[type=!player]" "clear Dev" "item replace entity Dev hotbar.0 with avengerscraftwars:groot_syringe" "tp Dev 0.5 -60 0.5 0 5"; sleep 2; shot 09_syringe
click 3; sleep 2; r "item replace entity Dev hotbar.0 with minecraft:air"; tap m; sleep 1.5; r "data get entity Dev Pos"; shot 10_groot_back
tap F5; sleep 1.2; shot 11_groot_front; r "item replace entity Dev hotbar.0 with minecraft:diamond_sword" "item replace entity Dev weapon.offhand with minecraft:crafting_table" "item replace entity Dev armor.chest with minecraft:iron_chestplate" "item replace entity Dev armor.head with minecraft:iron_helmet"; sleep 1.2; shot 12_groot_items
r "tp Dev 0.5 -60 0.5 60 5"; sleep 1.5; shot 13_groot_angle
r "item replace entity Dev weapon.offhand with minecraft:air" "tp Dev 0.5 -60 0.5 0 5"; tap F5; sleep 1
tap e; sleep 1.2; shot 14_inventory; tap Escape; sleep 0.5; tap h; sleep 1.5; shot 15_menu; tap Escape; sleep 0.5
# vine
r "kill @e[type=!player]" "summon husk 0.5 -60 6 {Health:40f,Attributes:[{Name:\"generic.max_health\",Base:40}]}" "summon husk 0.5 -60 9 {Health:40f,Attributes:[{Name:\"generic.max_health\",Base:40}]}" "tp Dev 0.5 -60 0.5 0 12"; sleep 0.3
tap r; sleep 0.15; shot 16_vine_first; r "data get entity @e[type=husk,limit=1,sort=nearest] Health"; sleep 2
tap F5; sleep 1; r "tp Dev 0.5 -60 0.5 25 10"; sleep 5; r "tp Dev 0.5 -60 0.5 0 10"; tap r; shot 17_vine_third; sleep 1
# roots
r "kill @e[type=!player]" "summon husk 2.5 -60 4 {Health:40f,Attributes:[{Name:\"generic.max_health\",Base:40}]}" "summon husk -2.5 -60 3 {Health:40f,Attributes:[{Name:\"generic.max_health\",Base:40}]}"; sleep 0.5; tap z; sleep 1; shot 18_roots; r "data get entity @e[type=husk,limit=1] Pos" "data get entity Dev Health"; sleep 2; r "data get entity @e[type=husk,limit=1] Pos"; shot 19_roots_later; sleep 4
# ball of branches
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 5" "effect give Dev minecraft:instant_health 1 3"; tap v; sleep 1.5; shot 20_dome_third; tap F5; sleep 0.4; tap F5; sleep 1; r "tp Dev 0.5 -60 0.5 0 0"; shot 21_dome_first
r "summon arrow 0.5 -58.5 7 {Motion:[0.0,0.05,-2.0]}" "summon husk 0.5 -60 5"; sleep 2; r "data get entity Dev Health" "data get entity @e[type=husk,limit=1] Pos"; shot 22_dome_husk; sleep 6; shot 23_dome_gone
# fireflies at night
r "kill @e[type=!player]" "time set midnight" "summon husk 3.5 -60 10 {NoAI:1b}" "tp Dev 0.5 -60 0.5 0 5"; tap g; sleep 2.5; shot 24_flies_first; tap F5; sleep 1.5; shot 25_flies_third; r "data get entity Dev ActiveEffects"
r "time set noon"
# chat
tap t; sleep 1; xdotool type --delay 120 "hello everyone"; sleep 0.5; tap Return; sleep 1.5; shot 26_chat
tap m; sleep 1.5; shot 27_human; tap t; sleep 1; xdotool type --delay 120 "just me now"; sleep 0.5; tap Return; sleep 1.5; shot 28_chat_human
r "stop"; sleep 10
pkill -9 java
ls -l client.log server.log > sizes.txt
for f in client.log server.log; do
  cut -c1-220 $f | sed 's/^\[[0-9:]*\]//' | head -n 300000 | sort | uniq -c | sort -rn | head -40 >> top.txt
  { head -n 2500 $f; echo ......; tail -n 1500 $f; } | cut -c1-400 > $f.cut; mv $f.cut $f
done
true
