# Feature implementation status

Target: Fabric 1.21.8. The Gradle/Loom build uses JDK 25; the game code targets Java 21. Install GeckoLib 5.2.2 for Fabric 1.21.8 alongside this mod and Fabric API. Run `./gradlew build`, then `./gradlew runNadyaTest` (Windows: `gradlew.bat`). CI runs both and the packaged-resource validator. Consult QA-MATRIX.md for tests and acceptance coverage.

## Author-supplied assets

See `geckolib-renderer-contract.md` for exact geometry/animation/texture IDs. Missing author models and paintings retain safe vanilla rendering; author art is not supplied in this patch. Record audio is not bundled. The 17 original effects and 67 original item/block textures are included; see ASSETS.md and SFX-LICENSES.json. Author's exact special book-signature nickname still needs configuration.

## Scope and known limitations

This feature iteration improves actual game mechanics, but is not complete 1:1 with every design requirement. Server/client multiplayer smoke tests remain necessary, including fallback rendering, actual entity freeze, the HUD and GUI. NPC structures are generated conservatively in suitable terrain and shops retain the existing custom payment GUI rather than a vanilla merchant UI. Several achievements still use approximate conditions; the exact set of 159 IDs, texts and display classifications is preserved.

- The World bounds freeze to 20 blocks and 128 entities. King Crimson projects a short collision-aware future path, not a fully simulated alternate future.
- Killer Queen marks and remotely detonates a carried item without damaging structures; persistence across logout/dimensions/stand extraction and transferred bombs is not implemented.
- Bites the Dust restores position and HP from an eligible 60-second snapshot. Inventory rearrangement is allowed only if its item/component/count multiset is unchanged, so trading or using an item cannot duplicate it. A full transaction-aware inventory rollback is not implemented.
- Crazy Diamond records bounded own block breaks, consumes matching material when restoring, and does not restore arbitrary structures or explosions. Gold Experience and The Hand restrict block changes to verified own placements to avoid griefing.
- Heaven's Door implements a readable book and a small set of bounded rules, with player opt-in. It does not expose arbitrary behavior editing.
- Made in Heaven accelerates bounded local effects; it does not change the global server tick rate. Sticky Fingers uses a temporary visual passage through a wall, not persistent zippers.
- Moody Blues replays time-aligned traced positions, turning and actions with particles, not a complete historical character animation. Paisley Park provides local collision-aware navigation guidance, not unrestricted global pathfinding. Harvest collects actual drops rather than rendering a swarm of helper entities.
- Pearl Jam produces edible effects and several bounded side-effect profiles. Wonder of U applies varied local accidents to recognized pursuers, not an unrestricted simulation of environmental disasters.

Do not infer runtime success from static checks, resource validation, or extracted pure-logic tests. Review the CI run for the exact commit and test in a disposable game world before relying on this build.
