#!/usr/bin/env python3
"""Independent JAR resource checker. --strict-assets fails missing mod assets."""
import argparse, json, pathlib, re, struct, sys, zipfile
EXPECTED=set(range(1,181))-{48,58,59,60,61,71,75,80,81,82,83,84,85,97,98,114,169,171,176,177,178}
NS='nadyamod'
failed=[]; pending=[]; passed=[]
def check(ok,msg): (passed if ok else failed).append(msg)
def ref(v):
    if isinstance(v,str) and v.startswith(NS+':'):return v.split(':',1)[1]
def asset(path,src,files):
    if path not in files:pending.append(f'{src} -> {path}')
def walk(x):
    if isinstance(x,dict):
        yield x
        for v in x.values():yield from walk(v)
    elif isinstance(x,list):
        for v in x:yield from walk(v)
def run(path,strict,canonical=None):
    failed.clear();pending.clear();passed.clear()
    with zipfile.ZipFile(path) as z:
        names=z.namelist();files=set(names)
        check(len(names)==len(files),'no duplicate ZIP entries')
        check(z.testzip() is None,'ZIP CRCs valid')
        data={}
        for p in names:
            if p.endswith('.json'):
                try:data[p]=json.loads(z.read(p))
                except Exception as e:failed.append(f'bad JSON {p}: {e}')
        f=data.get('fabric.mod.json',{})
        check(f.get('id')==NS,'mod ID')
        check(f.get('depends',{}).get('minecraft')=='1.21.8','Minecraft 1.21.8')
        check(f.get('depends',{}).get('fabricloader')=='>=0.17.0','Fabric Loader minimum 0.17.0')
        check(f.get('version') not in ('${version}',None),'manifest version substituted')
        for role,values in f.get('entrypoints',{}).items():
            for v in values:
                if isinstance(v,str):check(v.replace('.','/')+'.class' in files,f'entrypoint {role} {v}')
        for m in f.get('mixins',[]):
            p=m if isinstance(m,str) else m['config'];obj=data.get(p,{})
            check(bool(obj),f'mixin manifest {p}')
            for role in ('mixins','client','server'):
                for name in obj.get(role,[]):
                    check((obj['package']+'.'+name).replace('.','/')+'.class' in files,f'mixin {name}')
        adv={int(m.group(1)):x for k,x in data.items() if (m:=re.fullmatch(r'data/nadyamod/advancement/a(\d+)\.json',k))}
        check(set(adv)==EXPECTED,f'159 advancement IDs, missing {sorted(EXPECTED-set(adv))}, extra {sorted(set(adv)-EXPECTED)}')
        if canonical is not None:
            canon={a['n']:a for a in json.loads(canonical.read_text())}
            check(set(canon)==EXPECTED,'canonical achievement reference complete')
            for n,x in adv.items():
                if n not in canon:continue
                display=x.get('display',{}); title=display.get('title',{})
                title=title.get('text') if isinstance(title,dict) else title
                want=canon[n]
                check(title==want['title'],f'a{n} title mismatch: {title}')
                check(display.get('frame','task')==want['frame'],f'a{n} frame mismatch')
                check(display.get('hidden',False)==want['hidden'],f'a{n} hidden mismatch')

        for n,x in adv.items():
            parent=ref(x.get('parent'))
            if parent:check(re.fullmatch(r'a\d+',parent) and int(parent[1:]) in adv and parent!=f'a{n}',f'a{n} parent valid')
            check('done' in x.get('criteria',{}),f'a{n} expected criterion')
            seen=set();cur=n
            while cur in adv:
                if cur in seen:failed.append(f'advancement cycle a{n}');break
                seen.add(cur);par=ref(adv[cur].get('parent'))
                if not par or not re.fullmatch(r'a\d+',par):break
                cur=int(par[1:])
        for t,n in [('enchantment',4),('jukebox_song',8),('painting_variant',6)]:
            found=[p for p in data if p.startswith(f'data/{NS}/{t}/')]
            check(len(found)==n,f'{t}: required {n}, found {len(found)}')
        items={p.removeprefix(f'assets/{NS}/items/').removesuffix('.json') for p in data if p.startswith(f'assets/{NS}/items/')}
        required=set('money phone glasses needle hoop canvas embroidery tapestry photo femboy arrow disc mask red_stone ball raspberry milk kelp chocolate syrup infusion matcha cocoa tea bubble_tea'.split())|{f'thread_{i}' for i in range(16)}|{f'pizza_{i}' for i in range(6)}|{f'record_{i}' for i in 'judas bad_romance say_so red blood night dream giraffes'.split()}
        check(required<=items,f'item definitions missing: {sorted(required-items)}')
        for k,x in data.items():
            if k.startswith(f'assets/{NS}/items/'):
                for node in walk(x):
                    if v:=ref(node.get('model')):asset(f'assets/{NS}/models/{v}.json',k,files)
            if k.startswith(f'assets/{NS}/blockstates/'):
                for node in walk(x):
                    if v:=ref(node.get('model')):asset(f'assets/{NS}/models/{v}.json',k,files)
                if re.fullmatch(r'assets/nadyamod/blockstates/pizza_\d+\.json',k):
                    check(set(x.get('variants',{}))=={f'bites={i}' for i in range(8)},f'{k}: eight exact bites states')
            if k.startswith(f'data/{NS}/cat_variant/'):
                if v:=ref(x.get('asset_id')):asset(f'assets/{NS}/textures/{v}.png',k,files)
            if k.startswith(f'data/{NS}/wolf_variant/'):
                for v0 in x.get('assets',{}).values():
                    if v:=ref(v0):asset(f'assets/{NS}/textures/{v}.png',k,files)
            if k.startswith(f'assets/{NS}/models/'):
                if v:=ref(x.get('parent')):asset(f'assets/{NS}/models/{v}.json',k,files)
                for tex in x.get('textures',{}).values():
                    if v:=ref(tex):asset(f'assets/{NS}/textures/{v}.png',k,files)
            if k.startswith(f'data/{NS}/recipe/'):
                result=x.get('result',{})
                if isinstance(result,dict) and (v:=ref(result.get('id'))):check(v in items,f'{k}: result item definition {v}')
            if k.startswith(f'data/{NS}/painting_variant/'):
                if v:=ref(x.get('asset_id')):asset(f'assets/{NS}/textures/painting/{v}.png',k,files)
        for key,scale in [('glasses',0.78),('mask',0.82)]:
            model=data.get(f'assets/{NS}/models/item/{key}.json',{})
            head=model.get('display',{}).get('head',{})
            check(head.get('rotation')==[0,180,0] and head.get('translation')==[0,0,7.6] and head.get('scale')==[scale]*3,f'{key}: worn face transform')
            check(model.get('parent')=='minecraft:item/generated' and model.get('textures',{}).get('layer0')==f'nadyamod:item/{key}',f'{key}: preserve held icon and texture')
        sounds=data.get(f'assets/{NS}/sounds.json',{})
        check(bool(sounds),'sound registry present')
        for k,x in data.items():
            if k.startswith(f'data/{NS}/jukebox_song/'):
                event=x.get('sound_event',{});event=event.get('sound_id') if isinstance(event,dict) else event
                if v:=ref(event):check(v in sounds,f'{k}: sound event registered')
        for k,x in sounds.items():
            for s in x.get('sounds',[]):
                if isinstance(s,dict) and s.get('type')=='event':continue
                s=s if isinstance(s,str) else s.get('name')
                if v:=ref(s):asset(f'assets/{NS}/sounds/{v}.ogg',k,files)
        for p in names:
            if p.startswith(f'assets/{NS}/') and p.endswith('.png'):
                b=z.read(p);ok=len(b)>24 and b[:8]==b'\x89PNG\r\n\x1a\n' and b[12:16]==b'IHDR'
                check(ok,f'{p}: PNG signature')
                if ok:
                    w,h=struct.unpack('>II',b[16:24]);check(w>0 and h>0,f'{p}: dimensions {w}x{h}')
            if p.startswith(f'assets/{NS}/') and p.endswith('.ogg'):
                b=z.read(p);check(b.startswith(b'OggS') and b'\x01vorbis' in b[:512],f'{p}: Ogg Vorbis header')
    print(f'{len(passed)} package checks passed, {len(failed)} failed, {len(pending)} referenced assets missing; this is NOT gameplay proof.')
    for x in failed:print('FAIL',x)
    for x in pending:print('MISSING_ASSET',x)
    if pending and not strict: print('Resources are NOT complete; re-run --strict-assets once authorized assets supplied.')
    return int(bool(failed or strict and pending))
if __name__=='__main__':
    a=argparse.ArgumentParser();a.add_argument('jar',type=pathlib.Path);a.add_argument('--strict-assets',action='store_true');a.add_argument('--canonical',type=pathlib.Path);args=a.parse_args();sys.exit(run(args.jar,args.strict_assets,args.canonical))
