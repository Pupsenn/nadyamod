# НадяМод — GeckoLib renderer contract

Minecraft 1.21.8, Fabric, GeckoLib **5.2.2**. This patch is client-side visual code; `Stands.Visual` and `VisualGestures.VisualGesture` are expected from the implementation branch. The GeckoLib package is a required runtime dependency (`software.bernie.geckolib:geckolib-fabric-1.21.8:5.2.2`). Install GeckoLib 5.2.2 for Fabric 1.21.8 beside the mod jar. Never point a mod resource at the Blockbench `.bbmodel` project directly.

Each entity model uses:

- `src/main/resources/assets/nadyamod/geckolib/models/entity/<id>.geo.json`
- `src/main/resources/assets/nadyamod/geckolib/animations/entity/<id>.animation.json`
- `src/main/resources/assets/nadyamod/textures/entity/<id>.png`
- animation keys `animation.<id>.<state>`

The runtime first checks GeckoLib's baked model and animation maps, an idle key, and a readable nonempty PNG. Missing geometry, animation file/idle, or PNG leaves the previous vanilla renderer unchanged. An individual missing non-idle key falls back to idle, not a missing animation exception. The current art-integrated feature ships six author-derived animated entities and all fifteen stand models, textures and animations. If a custom resource is missing or invalid after a resource reload, the same conservative fallback applies.

The named NPC/boss replacements require the exact matching entity type/name and synchronized NoAI (the server uses NoAI for these special mobs). Normal animals and villagers continue using their original renderers. Бариста Тейку, Кассир Додо, Мишель, Игорь and Леонид are explicitly excluded from the custom geometry mapping and use native villager models, textures and animations even if previously exported GeckoLib art remains installed. No profession, name, trading or NPC behavior is changed. Elisey/puff use their actual registered types; all iron golems use MGE Heavy only when its assets are present. Entity logic, equipment, AI, gameplay, loot and hitboxes are not changed here. Visual gestures are server-triggered; game actions are not inferred from arbitrary private tags or chat. `stunned` remains until `wake`, entity despawn or world change. Missing optional animated clips fall back to idle. The contract handles `ram_telegraph`, `ram`, `stunned`, `wake`, `chat_cast`, `talk`, `grow`, `attack`, `shrink`, `tame` (when emitted). Stand pictures are drawn beside their player in an additional pass, never replacing the player. A hidden/revoked `standId=-1` always deletes another viewer’s visual immediately. Only the local owner may finish an already-known stand’s dismiss animation for 30 ticks; repeated hidden refreshes never restart or extend it. No previously unknown stand ID is disclosed. Stale state expires after 60 ticks and clears on disconnect or world switch.

## Independent pure contract checks

```sh
mkdir -p /tmp/nadya-geo-check
java -m jdk.compiler/com.sun.tools.javac.Main -d /tmp/nadya-geo-check \
  src/client/java/me/vitalevich/client/geo/GeoAssetContract.java tests/geo/GeoAssetContractTest.java
java -cp /tmp/nadya-geo-check me.vitalevich.client.geo.GeoAssetContractTest
```

Full compile/client and resource reload test require Gradle and the mod dependencies. In-game verification (when author exports are available) should include one normal vs NoAI named goat, normal villager vs NPC, iron golem missing and present art, pets with complete/missing assets, player stand visibility to unauthorized and authorized viewers, all animation action states and F3+T resource reload. The current art-integrated build is verified with the independent strict asset validator and real integrated client test; consult the exact commit CI for rendered-bone evidence.
