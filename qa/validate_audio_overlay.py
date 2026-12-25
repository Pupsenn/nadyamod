#!/usr/bin/env python3
"""Validate owner's 13 converted uploads against independently checked bytes and live resource mappings."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile

RECORDS = ('judas','bad_romance','say_so','red','blood','night','dream','giraffes')
SFX = ('player/to_be_continued','villager/ambient_1','villager/ambient_2','villager/ambient_3','mge/golem')

def check(ok, message):
    if not ok: raise AssertionError(message)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('jar',type=Path)
    parser.add_argument('--manifest',type=Path,default=Path('docs/AUDIO-INTEGRITY.json'))
    parser.add_argument('--decode',action='store_true',help='Decode every actual packaged OGG with ffmpeg, no playback')
    args=parser.parse_args()
    m=json.loads(args.manifest.read_text(encoding='utf-8'))
    expected={f'nadyamod:records/{r}' for r in RECORDS}|{f'nadyamod:{p}' for p in SFX}
    check(len(m['files'])==13 and {f['asset'] for f in m['files']}==expected,'Exact 13 owner-supplied assets in manifest')
    with zipfile.ZipFile(args.jar) as z:
        names=z.namelist()
        sounds=json.loads(z.read('assets/nadyamod/sounds.json'))
        villager=json.loads(z.read('assets/minecraft/sounds.json'))['entity.villager.ambient']
        check(villager.get('replace') is True,'Villager ambient replaces, not appends to vanilla')
        check(villager.get('sounds')==[{'name':f'nadyamod:villager/ambient_{n}'} for n in (1,2,3)],'Three exact supplied ambient clips')
        for event in ('mge.golem_hurt','mge.golem_attack','mge.golem_death'):
            check(sounds[event]['sounds']==[{'name':'nadyamod:mge/golem'}],f'{event} must use supplied MGE recording')
        check(sounds['to_be_continued']['sounds']==[{'name':'nadyamod:player/to_be_continued'}],'Death event uses exact user upload')
        for f in m['files']:
            asset=f['asset']; path='assets/nadyamod/sounds/'+asset.split(':',1)[1]+'.ogg'
            check(names.count(path)==1,f'{path}: must appear once')
            raw=z.read(path)
            check(raw.startswith(b'OggS') and len(raw)==f['bytes'] and hashlib.sha256(raw).hexdigest()==f['sha256'],f'{path}: exact verified Ogg Vorbis payload')
            if args.decode:
                proc=subprocess.run(['ffmpeg','-v','error','-xerror','-i','pipe:0','-f','null','-'],input=raw,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE,timeout=60)
                check(proc.returncode==0,f'{path}: FFmpeg decode failed: {proc.stderr[:500]!r}')
            if asset.startswith('nadyamod:records/'):
                record=asset.split('/')[-1]; event='music_disc.'+record
                check(sounds[event]['sounds']==[{'name':asset,'stream':True}],f'{record}: streaming exact source')
                song=json.loads(z.read(f'data/nadyamod/jukebox_song/{record}.json'))
                check(song['sound_event']=={'sound_id':f'nadyamod:{event}'},f'{record}: jukebox references correct event')
                duration=song['length_in_seconds']
                check(abs(duration-f['jukebox_seconds'])<1e-6 and 0<=duration-f['duration_seconds']<.051,f'{record}: exact duration, no premature cutoff')
    print('NADYA_AUDIO_OVERLAY_PASSED: 13/13 exact uploaded OGG payloads, 8 streamed records with exact durations, 3 MGE aliases, 3 villager replacements, death event; full decode='+str(args.decode)+'; playback device not tested')

if __name__=='__main__': main()
