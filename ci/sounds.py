import json, glob, os
mine = json.load(open('src/main/resources/assets/avengerscraftwars/sounds.json'))
want = {s['name'].split(':')[1] for e in mine.values() for s in e['sounds']}
home = os.path.expanduser('~/.gradle/caches/forge_gradle/assets')
index = glob.glob(home + '/indexes/*.json')[0]
h = json.load(open(index))['objects']['minecraft/sounds.json']['hash']
have = set(json.load(open(f'{home}/objects/{h[:2]}/{h}')))
print('checked', len(want), 'sounds; missing:', sorted(want - have))
