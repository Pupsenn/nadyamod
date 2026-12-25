#!/usr/bin/env python3
"""Strict NadyaMod author/generated art validation; source resources directory or actual JAR.
No external dependencies. Runtime bake/render is separately verified by client GameTest.
"""
import argparse, binascii, json, math, struct, sys, zipfile, zlib
from pathlib import Path

STANDS='the_world king_crimson killer_queen bites_the_dust crazy_diamond gold_experience the_hand heavens_door made_in_heaven sticky_fingers moody_blues paisley_park harvest pearl_jam wonder_of_u'.split()
SPECIAL={
 'wild_boar':'idle walk run ram_telegraph ram stunned wake hurt death',
 'karalyunets':'idle walk chat_cast hurt death','elisey':'idle walk hurt death',
 'puff':'idle walk sit tame hurt death','papa':'idle walk talk grow attack shrink','mge_heavy':'idle walk attack hurt death'}
ANIMS={**{i:'idle summon use extra dismiss'.split() for i in STANDS},**{i:s.split() for i,s in SPECIAL.items()}}
DIMS={'wild_boar':(128,128),'mge_heavy':(128,128),'papa':(128,128),'puff':(64,64),'elisey':(64,64),'karalyunets':(64,64),**{i:(128,128) for i in STANDS}}
PAINTS=['femboy']+[f'photo_{i}' for i in range(1,6)]
BASE='assets/nadyamod/'

def check(ok,msg):
 if not ok: raise ValueError(msg)

def vec(value,n,msg):
 check(isinstance(value,list) and len(value)==n and all(isinstance(v,(int,float)) and not isinstance(v,bool) and math.isfinite(v) for v in value),msg)
 return value

def png(blob, name):
 check(blob[:8]==b'\x89PNG\r\n\x1a\n',f'{name}: invalid PNG signature')
 at=8; chunks=[]; header=None; ended=False
 while at<len(blob):
  check(at+12<=len(blob),f'{name}: truncated chunk')
  length=struct.unpack_from('>I',blob,at)[0]; kind=blob[at+4:at+8]; end=at+8+length
  check(end+4<=len(blob),f'{name}: invalid chunk length')
  data=blob[at+8:end]; crc=struct.unpack_from('>I',blob,end)[0]
  check((binascii.crc32(kind+data)&0xffffffff)==crc,f'{name}: CRC')
  if kind==b'IHDR':
   check(len(data)==13 and header is None,f'{name}: IHDR'); header=struct.unpack('>IIBBBBB',data)
  elif kind==b'IDAT':chunks.append(data)
  elif kind==b'IEND':ended=True;break
  at=end+4
 check(header is not None and chunks and ended,f'{name}: incomplete PNG')
 w,h,depth,color,compress,filter_method,interlace=header
 check(0<w<=4096 and 0<h<=4096 and compress==filter_method==0,f'{name}: invalid dimensions/encoding')
 raw=zlib.decompress(b''.join(chunks));channels={0:1,2:3,3:1,4:2,6:4}.get(color)
 check(channels is not None and depth in (1,2,4,8,16),f'{name}: invalid pixel format')
 if interlace==0:
  stride=(w*channels*depth+7)//8; check(len(raw)==h*(stride+1),f'{name}: wrong scanline bytes')
  check(all(raw[y*(stride+1)]<=4 for y in range(h)),f'{name}: invalid filter')
  # For 8-bit RGBA, reconstruct filtered rows and reject an entirely transparent atlas.
  if color==6 and depth==8:
   prev=bytearray(stride); nonzero=False
   for y in range(h):
    start=y*(stride+1); mode=raw[start]; row=bytearray(raw[start+1:start+1+stride]);
    for x in range(stride):
     a=row[x-4] if x>=4 else 0; b=prev[x]; c=prev[x-4] if x>=4 else 0
     if mode==1:v=a
     elif mode==2:v=b
     elif mode==3:v=(a+b)//2
     elif mode==4:
      p=a+b-c; pa,pb,pc=abs(p-a),abs(p-b),abs(p-c); v=a if pa<=pb and pa<=pc else b if pb<=pc else c
     else:v=0
     row[x]=(row[x]+v)&255
    nonzero|=any(row[3::4]);prev=row
   check(nonzero,f'{name}: fully transparent texture')
 else: check(interlace==1 and raw,f'{name}: invalid interlace')
 return w,h

def uv_bounds(uv,size,dims,label):
 w,h=dims; dx,dy,dz=size; eps=.001
 def bounds(origin,extent):
  u,v=origin; a,b=extent; check(min(u,u+a)>=-eps and min(v,v+b)>=-eps and max(u,u+a)<=w+eps and max(v,v+b)<=h+eps,f'{label}: UV outside {w}x{h}: {origin}+{extent}')
 if isinstance(uv,list): bounds(vec(uv,2,label+' box uv'),[2*(dx+dz),dy+dz])
 elif isinstance(uv,dict):
  check(bool(uv),label+' empty face uv')
  default={'north':[dx,dy],'south':[dx,dy],'east':[dz,dy],'west':[dz,dy],'up':[dx,dz],'down':[dx,dz]}
  for face,value in uv.items():
   check(face in default and isinstance(value,dict),label+' invalid UV face '+str(face))
   bounds(vec(value.get('uv'),2,label+' face uv'),vec(value.get('uv_size',default[face]),2,label+' face uv_size'))
 else:raise ValueError(label+' missing UV')

def geometry(read,asset):
 path=BASE+'geckolib/models/entity/'+asset+'.geo.json'; obj=json.loads(read(path)); entries=obj.get('minecraft:geometry')
 check(isinstance(entries,list) and len(entries)==1,path+': expected one geometry')
 geo=entries[0];desc=geo.get('description',{});dims=(desc.get('texture_width'),desc.get('texture_height'))
 check(dims==DIMS[asset],f'{asset}: geometry texture dimensions {dims} != {DIMS[asset]}')
 tex=BASE+'textures/entity/'+asset+'.png';check(png(read(tex),tex)==dims,f'{asset}: PNG geometry mismatch')
 bones=geo.get('bones');check(isinstance(bones,list) and bones,path+': empty bones')
 names={}; cube_count=0
 for bone in bones:
  name=bone.get('name');check(isinstance(name,str) and name and name not in names,f'{asset}: missing/duplicate bone {name}');names[name]=bone
  if 'pivot' in bone:vec(bone['pivot'],3,asset+':bone pivot')
  for cube in bone.get('cubes',[]):
   size=vec(cube.get('size'),3,asset+':cube size');check(all(v>=0 for v in size) and sum(v>0 for v in size)>=2,f'{asset}: invalid cube size {size}')
   vec(cube.get('origin'),3,asset+':cube origin');uv_bounds(cube.get('uv'),size,dims,f'{asset}/{name}');cube_count+=1
 check(cube_count>0,f'{asset}: no rendered cubes')
 for name,b in names.items():
  seen={name}; parent=b.get('parent')
  while parent is not None:
   check(parent in names and parent not in seen,f'{asset}: missing/cyclic parent {parent}');seen.add(parent);parent=names[parent].get('parent')
 return names,cube_count

def numeric_values(value):
 if isinstance(value,(int,float)) and not isinstance(value,bool):yield value
 elif isinstance(value,list):
  for v in value:yield from numeric_values(v)
 elif isinstance(value,dict):
  for v in value.values():yield from numeric_values(v)

def animations(read,asset,bones):
 path=BASE+'geckolib/animations/entity/'+asset+'.animation.json';obj=json.loads(read(path));anims=obj.get('animations',{})
 nodes=0
 for state in ANIMS[asset]:
  key=f'animation.{asset}.{state}';anim=anims.get(key)
  check(isinstance(anim,dict),f'{asset}: missing loaded animation {key}')
  if 'animation_length' in anim:check(isinstance(anim['animation_length'],(int,float)) and anim['animation_length']>0 and math.isfinite(anim['animation_length']),key+': invalid duration')
  tracks=anim.get('bones');check(isinstance(tracks,dict) and tracks,key+': empty bone motion'); motion=False
  for bone,channels in tracks.items():
   check(bone in bones,key+': unknown bone '+bone);check(isinstance(channels,dict),key+': malformed track')
   for channel,value in channels.items():
    if channel not in ('rotation','position','scale'):continue
    vals=list(numeric_values(value));check(vals and all(math.isfinite(v) for v in vals),key+': missing or nonfinite transform');neutral=1 if channel=='scale' else 0
    motion|=any(abs(v-neutral)>1e-6 for v in vals);nodes+=1
  check(motion,key+': no non-neutral actual bone transforms')
 return nodes

def run(read):
 cubes=tracks=0
 for asset in ANIMS:
  b,c=geometry(read,asset);cubes+=c;tracks+=animations(read,asset,b)
 for i in PAINTS:
  path=BASE+'textures/painting/'+i+'.png';check(png(read(path),path)==(64,64),i+': author painting texture dimensions')
  v=json.loads(read('data/nadyamod/painting_variant/'+i+'.json'));check(v.get('asset_id')=='nadyamod:'+i,i+': painting fallback still active')
  check(v.get('width')==v.get('height')==1,i+': painting variant geometry')
 pets={'entity/cat/grey_tabby':'cat_variant/grey_tabby','entity/wolf/samoyed':'wolf_variant/samoyed','entity/wolf/samoyed_tame':'wolf_variant/samoyed','entity/wolf/samoyed_angry':'wolf_variant/samoyed'}
 for tex,variant in pets.items():
  path=BASE+'textures/'+tex+'.png';check(png(read(path),path)==(64,32),tex+': vanilla UV atlas must be 64x32')
  v=json.loads(read('data/nadyamod/'+variant+'.json')); expected='nadyamod:'+tex
  if tex.startswith('entity/cat'):check(v.get('asset_id')==expected,tex+': fallback cat')
  else:
   state='tame' if tex.endswith('_tame') else 'angry' if tex.endswith('_angry') else 'wild';check(v.get('assets',{}).get(state)==expected,tex+': fallback wolf')
 print(f'ART_OVERLAY_VALIDATION_PASSED: {len(ANIMS)} geometry/texture pairs, {sum(map(len,ANIMS.values()))} animated states, {cubes} cubes, {tracks} bone-channel tracks, 6 paintings + 4 native pet textures; runtime separately tested')

if __name__=='__main__':
 parser=argparse.ArgumentParser();parser.add_argument('source',type=Path);args=parser.parse_args()
 try:
  if args.source.is_dir():run(lambda path:(args.source/path).read_bytes())
  else:
   with zipfile.ZipFile(args.source) as z:run(z.read)
 except (ValueError,KeyError,OSError,zipfile.BadZipFile,struct.error,zlib.error) as e: print('ART_OVERLAY_VALIDATION_FAILED:',e,file=sys.stderr);sys.exit(1)
