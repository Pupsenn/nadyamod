# НадяМод — GeckoLib renderer contract

Minecraft 1.21.8, Fabric, GeckoLib **5.2.2**. This patch is client-side visual code; `Stands.Visual` and `VisualGestures.VisualGesture` are expected from the implementation branch. The GeckoLib package is a required runtime dependency (`software.bernie.geckolib:geckolib-fabric-1.21.8:5.2.2`). Install GeckoLib 5.2.2 for Fabric 1.21.8 beside the mod jar. Never point a mod resource at the Blockbench `.bbmodel` project directly.

Each entity model uses:

- `src/main/resources/assets/nadyamod/geckolib/models/entity/<id>.geo.json`
- `src/main/resources/assets/nadyamod/geckolib/animations/entity/<id>.animation.json`
- `src/main/resources/assets/nadyamod/textures/entity/<id>.png`
- animation keys `animation.<id>.<state>`

The runtime first checks GeckoLib's baked model and animation maps, an idle key, and a readable nonempty PNG. Missing geometry, animation file/idle, or PNG leaves the previous vanilla renderer unchanged. An individual missing non-idle key falls back to idle, not a missing animation exception. No art is shipped by this patch. Stands have no prior entity geometry; absent art means no visible stand model, while gameplay remains unchanged.

The named NPC/boss replacements require the exact matching entity type/name and synchronized NoAI (the server uses NoAI for these special mobs). Normal animals and villagers continue using their original renderers. Elisey/puff use their actual registered types; all iron golems use MGE Heavy only when its assets are present. Entity logic, equipment, AI, gameplay, loot and hitboxes are not changed here. Visual gestures are server-triggered; game actions are not inferred from arbitrary private tags or chat. `stunned` remains until `wake`, entity despawn or world change. Missing optional animated clips fall back to idle. The contract handles `ram_telegraph`, `ram`, `stunned`, `wake`, `chat_cast`, `talk`, `grow`, `attack`, `shrink`, `tame` (when emitted). Stand pictures are drawn beside their player in an additional pass, never replacing the player. A hidden/revoked `standId=-1` always deletes the visual immediately (including dismiss); server may send the old visible ID+action 4 only to an authorized viewer if it wants to show a dismiss clip. Stale state expires after 60 ticks and clears on disconnect or world switch.

## Independent pure contract checks

```sh
mkdir -p /tmp/nadya-geo-check
java -m jdk.compiler/com.sun.tools.javac.Main -d /tmp/nadya-geo-check \
  src/client/java/me/vitalevich/client/geo/GeoAssetContract.java tests/geo/GeoAssetContractTest.java
java -cp /tmp/nadya-geo-check me.vitalevich.client.geo.GeoAssetContractTest
```

Full compile/client and resource reload test require Gradle and the mod dependencies. In-game verification (when author exports are available) should include one normal vs NoAI named goat, normal villager vs NPC, iron golem missing and present art, pets with complete/missing assets, player stand visibility to unauthorized and authorized viewers, all animation action states and F3+T resource reload. The patch itself does not contain real authored geometry; runtime success with user art cannot be claimed until those files are supplied and exercised.
