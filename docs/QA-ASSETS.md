# Надя: строгая приёмка авторских и новых 3D-ресурсов

Предыдущий подтверждённый baseline: 2cc184c81526820eb7f1fbdadd252eaba14e8cb7, GitHub Actions 51821371015, 26 server GT, 1020 package checks/0 failures, реальный client smoke PASS. Этот baseline подтверждал только vanilla fallback без пользовательской геометрии, а не новые модели.

## Статический ресурсный контракт

`python3 qa/validate_art_overlay.py src/main/resources` и `python3 qa/validate_art_overlay.py build/libs/<actual jar>` проверяют одни и те же реальные ресурсы в source и production JAR: 15 стендов + 6 supplied mob conversions, 21 PNG/geometry/animation троек, уникальные кости/ацикличные родители, UV face/box bounds в действительном atlas, 110 обязательных animation state clips с валидными именами существующих костей и хотя бы одним non-neutral transform в каждом клипе. 6 картин строго 64×64 и их реальные custom asset_id, нативные 64×32 cat/wolf wild/tame/angry texture IDs в registry, отсутствие подмены vanilla fallback. PNG CRC/scanlines, непрозрачная область для RGBA. `docs/ART-INTEGRITY.json`: отдельно сверены SHA-256 всех 73 ресурсов, в том числе происхождение оригинала/сгенерированного.

Промежуточный фактический source check: 21 geometry/texture pairs, 110 states, 373 cubes, 588 bone-channel tracks, 6 paintings + 4 native pet textures PASS; 73/73 manifest hashes exact. Это ещё не доказательство рендера в Minecraft.

## Настоящий client GameTest, fixture-only entrypoint

`./gradlew -PnadyaClientSmoke runClientGameTest --no-daemon --no-configuration-cache` в отдельном временном integrated world. Стандартный CI Xvfb/llvmpipe, no real server, no user account, existing JAR step before the client run.

- Проверить `GeoRuntime.readyFor` и exact baked states для всех 21 ресурсов, не только file existence.
- Все 15 стендов: настоящий `/stand summon`, валидные S2C use/extra payload, idle, реальное dismiss-командное действие. Для каждого состояния требуется actual Gecko `postRender` witness, идентификатор resource и state, nonzero frames/bones. Для idle проверяется реальное изменение хеша трансформов костей. Скриншот (3rd-person camera), central framebuffer pixel delta ≥50 против off baseline, explicit copy в `build/run/clientGameTest/nadya-asset-evidence/`.
- Все 6 пользовательских mobs: реальный NoAI named/custom mob, настоящий selected dispatcher renderer == авторский Geo renderer, real idle animation witness/pose delta, реальный framebuffer до/после, special action witness `ram/chat_cast/hurt/tame/grow/attack`. Это проверка renderer/animation; не заменяет тест всей AI механики.
- Пять service NPC `Бариста Тейку`, `Кассир Додо`, `Мишель`, `Игорь`, `Леонид`: стандартный VillagerRenderer, no custom replacement, row screenshot.
- Native cat grey_tabby, wolf samoyed: client variant and renderer's exact selected texture path; transition wild→tame→angry, screenshot each.
- Шесть 1×1 paintings: настоящие entity на тестовой стене, client synced registry `assetId` и selected atlas sprite ID совпадают custom ID; общий снимок.
- Отдельный `NADYA_ASSET_SMOKE_PASSED` marker после всех assertions; upload screenshots and logs. Не засчитывать только `BUILD SUCCESSFUL`, если marker отсутствует; клиентский тест должен действительно запуститься.

## Оставшиеся ручные проверки после зелёной CI

Человек оценивает позы, лицевую/заднюю ориентацию, точные художественные анимации каждой конечности, пропорции авторских моделей, волка и кота, расположение и читаемость всех картин. F3+T с изменённым пользовательским resource pack, реальная third-person и first-person camera, две и больше персонажей (видимость stand владельцу/другим), нагрузка/сеть. CI виртуальный GPU, audio device может отсутствовать: actual playback не гарантирован. Не проводить тест на рабочем Letopis VPS.
