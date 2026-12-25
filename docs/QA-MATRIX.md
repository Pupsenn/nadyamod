# NadyaMod — независимая матрица приёмки

Источник: канонический дизайн 25.12.2026, 159 достижений; Minecraft Java 1.21.8, Fabric. Ветка feature/nadya-fabric-1218. Baseline d5fec8ffa01955cea2751208bdf6d72149f138db. **Статическое чтение и проверки синтетических fixtures не являются запуском Minecraft.**

## Проверенные исходные факты

- GitHub Actions run 51808480733: baseline build success (job 160167746303); server GameTest не запускался данным workflow.
- Изолированная локальная сборка через wrapper до конфигурации не стартовала из-за недоступного HTTPS Gradle. Агент реализации отдельно загрузил официальный Gradle и решает разрешение зависимостей без параллельной нагрузки.
- 159 уникальных номеров достижений; удалены точно 21: 48, 58–61,71,75,80–85,97,98,114,169,171,176–178. 41 проверенный baseline JSON синтаксически валиден.
- Независимый валидатор JAR: пять synthetic fixture тестов проходят (положительный, missing asset strict/non-strict, missing advancement, cycle). Проверка реального JAR отдельно. Добавлен отдельный 159-row canonical contract для title/frame/hidden; статическая сверка промежуточного checkout: 0 несовпадений, 477 сравнений.
- Изолированная Java21 проверка дословно извлечённых чистых методов portion, payout, cooldownTicks, choosePhoto, damageFor, weights: 1361 assert PASS. Не является Minecraft runtime.
- Извлечённый GeckoLib GeoAssetContractTest, Java21: PASS; клиентский render/reload не исполнялся. GeckoLib 5.2.2 Fabric 1.21.8 является обязательной зависимостью.
- Новые ресурсы (промежуточный checkout): 67 RGBA 16×16 текстур (55 предметов +12 блоков), PIL verify и непустой alpha; 17 OGG через ffprobe Vorbis, mono, 48 kHz, длительность 0,19–1,02 с. Все 17 SFX registry/event IDs и файлы совпадают, как и набор 55 item icons. Это не проверка фактического воспроизведения в игре.

## Подтверждённая первая версия перед второй итерацией

Commit 0299a3923506f5fb9781d8acae2c19cf10d20f19, GitHub Actions run 51816270528, job 160192587633: checkout точного SHA, Gradle build 59s success, отдельный Fabric GameTest 18s success, лог «All 10 required tests passed :)». JAR validator: 1018/0, 8 отсутствующих лицензированных record OGG, Artifacts 17860112280, 724799 bytes, SHA-256 ZIP ea6f08615e708044d05c34b918e5484490b6ca6369467d87c853e4feb69c9855. Non-fatal warnings: GeckoLib client-target mixin отсутствует на dedicated server, отсутствовали server.properties/eula.txt в новом временном мире, untranslated tags, deprecated mock API and Java25 native access. Это подтверждает выделенный тестовый сервер и сборку клиентского кода, но не реальный клиентский рендер/GUI или длительное сохранение мира.

## Команды повторения

В отдельной копии checkout (не в основном мире):
```bash
./gradlew clean build --no-daemon
./gradlew runNadyaTest --no-daemon
python3 qa/validate_nadya_jar.py --canonical qa/advancement_contract.json build/libs/nadyamod-1.0.0.jar
# после доставки авторизованных пользовательских моделей/звуковой дорожки:
python3 qa/validate_nadya_jar.py --strict-assets --canonical qa/advancement_contract.json build/libs/nadyamod-1.0.0.jar
```
Имя JAR уточнить по фактическому build/libs. Отдельно запустить клиент и выделенный сервер, создать новый мир; не тестировать на реальном мире сервера. Проверить, что GameTest действительно сообщил число тестов/ошибок и завершился, а не только Gradle compile.

## GameTest-сценарии (первая группа уже проходила; вторая ожидает запуска на точном v2 commit)

| ID | Проверка | Ожидается |
|---|---|---|
| GT-01 | PizzasConsumeEightActualBlockInteractions | 6 пицц, голодный игрок ПКМ 8 раз; при полном голоде отказ; ровно один кусочек за действие; после 8 исчезает; восстановление 14/16/18/20/20/20 ед. |
| GT-02 | MoneyStacksAndDebitAreAtomic | 64+3, отрицательная/лишняя сумма не изменяет баланс; расход 65 →2; 0 без побочных эффектов; остаток списывается. |
| GT-03 | PayoutAndPersistentAccountAreExact | 2×/0 для разных ставок, active stake/due/direction/streak/net переживают сериализацию; одна актуальная запись после завершения. |
| GT-04 | StandCooldownSurvivesFreshStateAndRespawn | 200/140 ticks, очистка mutable state не обнуляет deadline, COPY_FROM сохраняет способность/вампиризм/достижение/remaining, отдельно по игрокам. |
| GT-05 | GalleryDoesNotRepeatUntilCollectionComplete | 32 маски коллекции × 20 стартовых индексов, выбор не повторяется до исчерпания, потом допустимый слот, исходный set неизменен. |
| GT-06 | Существующий NadyaChecks.content | Реальная ванильная brewing mix API: четыре двухступенчатые цепочки, 159 registry advancement, 4 enchantments, 8 jukebox songs, 6 painting variants. |
| GT-07 | Новый NadyaChecks.pizzaAndSounds | 8 состояний, суммы голода, BlockItem, звуковые event IDs; проверка registry, а не воспроизведение. |
| GT-08 | SteelBallThresholdsAndStandRarity | 4/8/12/16 по граничным ticks; 15 весов суммарно 200 и категории 50/30/15/5%. |
| GT-09 | StandRewindInventoryConservation | Разрешение только при равных multisets item+components+count, включая перестановку/слияние; lost, gained, variant, damaged запрещены; входы неизменны. |
| GT-10 | forbiddenAdvancementCommandCannotGrantProgress | Командный dispatcher отклоняет произвольное получение 10 достижений; только фактическая поза #147 разрешена, повтор активной позы отклонён. |
| GT-11 | failedStandActivationCannotAwardOrResetCooldown | Нет способности/отозван/на cooldown/нет подходящей цели: нет ложного успешного cast и награды; cooldown сохраняется. |
| GT-12 | ownBlockEffectsDoNotGriefAndRestoreConsumesMaterial | Нельзя стирать исходный или чужой блок; изменение типа инвалидирует доказательство; восстановление без материала невозможно, успешное требует ровно 1 и не повторяется. |
| GT-13 | cortisolCalmIsClamped | Scoreboard кортизола: отрицательное облегчение не увеличивает, точное понижение, нижний предел 0. |
| GT-14 | posePayloadRejectsInvalidChoiceAndStaleState | Пакет с неверным ID не создаёт позу; валидная 0–2, повтор активной отклоняется, остановка -1, spectator отказ. |
| GT-15 | bossFightFlagsBelongToExactBossAndParticipant | Два boss entity и два UUID не разделяют флаги; сторонний свидетель не ломает solo, сторонний урон ломает. |
| GT-16 | boarStunUsesRealSunflowerInteractionAndDamageWakesIt | Реальный callback: палка не даёт ступор; подсолнух ступор и #70, фактический hurt снимает ступор. |
| GT-17 | persistedStandCheckpointAndBombAreScopedAndOneShot | Roundtrip checkpoint сохраняет HP/pos/time/dim без inventory; возраст 60–62s, wrong dim, NaN, malformed reject; alive-copy сохраняет, death-copy не сохраняет rewind; bomb right owner-only и одноразовый. |
| GT-18 | actualPhoneTradeReservesOnceAndSettlesExactlyOnce | Реальный server trade требует телефон и допустимые параметры; ставку резервирует один раз; 10s deadline; детерминированные ветки payout 2×/0, stale/replay отказ; ledger/streak exact. |
| GT-19 | actualShopClickRejectsStaleMenuAndUnauthorizedTransactions | Реальный Shop.clicked: stale/right/shift, lack funds, distant/spectator не изменяют деньги/товары; 15 coins buys one matcha; berry sale exact. |
| GT-20 | embroideryPriceUsesBoundedActualGridAndCorrectItem | Все пороги 0–256, цвет 1–16 и ровно 256 cells; поддельные цвета, неправильная длина, чужой item не дают цены. |


## Полная игровая приёмка (нужен клиент/сервер, не утверждать успешной без доказательств)

| Группа | Сценарий | Критерий |
|---|---|---|
| INIT | Новый игрок, переподключение, смерть, смена измерения и полный inventory | Ровно одна первая пара очков, слот голова, blur снять/надеть; GUI читаем. |
| WORLD | Новый сид и заранее застроенный мир | Малина в равнинах, куст аналог ягод; Тейку близко спавна, клуб ≤1000, Додо; не портить существующие постройки; NPC не дублировать при загрузке чанка/сервера. |
| SHOP | Покупки/продажи, магазины повторно | 4 напитка, 2 пластинки, 6 пицц по точному прайсу; 1 ягода=1; все пороги вышивки; отсутствие кошелька; при нехватке средств ничего не начислить. |
| BOSS1 | Кабан ночью, та же область, ступор | Ночь/равнины, агрессия, таран, невысокий HP; ПКМ подсолнухом → ступор; Shift двигаться не будит, без Shift будит, попадание будит; фото, +15, диск Сон купца. |
| BOSS2 | Подпись книги «Ерохина» | 1 босс, все 7 точных реплик, различный не физический по дизайну урон; кортизол 0–100; max nausea/vomit каждые 200 tick; смерть/победа/бабл-ти сбрасывают/понижают; +100 и диск. |
| PAPA | Подвести Каралюнца к Папе | ×5, один удар, возврат к прежнему масштабу, отсутствие зависшего масштаба после разгрузки. |
| BREW | Полный цикл ингредиентов и молоко | Milk bottle от коровы; 4 напитка из brewing; 4 достижение только варения, не перепродажи; промежуточные стадии. |
| EFFECT | Матча, какао, бабл-ти, чай | 8/10/15 мин; только заданные эффекты, чай 15с негатив затем Strength/Resistance II; губка становится мокрой, нет негативных эффектов; иммунитет к яду, −30% cooldown, видимость других стендов. |
| BOOK | Подписать любое содержание, одну точку, 10/100 книг | Гонорар ровно +5 либо +500 на особый ник (не задан), владелец конфигурирует; без ограничений; отсутствие повторного вознаграждения одного успешного signing packet. |
| PHONE | Открыть, выбрать пять активов, вручную, preset, всё | Только телефон и один app; 10с, 50/50, reserve once, one active; рост/спад отображаются/расчёт; закрытие/перезайти не отменяет; три wins/defeats подряд; не принимается пакет без телефона/при недостатке; серверная проверка суммы. |
| EMB | 16×16, 16 цветов, click/drag, erase, zoom, pick, line | 0.5s, 0.1s под матчей; 1 нить/64, игла 2048, расход канвы, пяльцы обратно; сохранение и передача item; metadata имя автор размер стежки цвета время; hang 1×1, gift, sale, refund. 64 уникальных → -1 cortisol. |
| ENCH | 0 полок, 1 level/1 lapis, 4 книги/предметы | Только 1 уровень, exact authorship lore, все четыре. Паутинка только lethal, 5с, 5мин, удар срыв/исходный урон; В чаще сбрасывает агро 16 блоков кроме боссов; Нос Shift 32 or 128 near Dodo; Ворота Расёмон 0/10/25/50/100%. |
| PET | Cat and wolf breeds, Чиикава, Елисей, голем | Vanilla behaviour variants; cat sleeps belly; taming persists, wolf/cat/companion achievements; cow-like Elisey drops needle+painting, 10% or configured small disc chance; golem model/SFX only, vanilla AI/hitbox. |
| STAND-ARROW | Стрела/диск/стальной шар | 3-sec hold, 85/15 and exact normalized types; consumption once, one stand only; death/rejoin/dimension persistence; disc stores own ability; transfer no duplication; ball hold/release, 4/8/12/16 dmg and return 80 blocks, durability512. |
| VAMP | Маска/камень/лечение | Маска disappears; Regen/Strength I, +5 hearts, underwater breathing, blood, no normal food, sun burn; drink allowed; survives death; stone upgrades II +5 hearts and sun immunity; weakness+gold apple →60s cure. |
| STAND-15 | Каждые 15 способности R/Z/X/C | Проверить функциональные эффекты отдельно по design §7, HUD name/cooldown, player ownership, permissions, intentional no item duplication, no free reset on logout. См. подробности ниже. |
| GALLERY | Фото выпадение, сбор/размещение и диск | 5 временных слотов фото + femboy; no-repeat until complete; карточка/вариант стабилен после получения; no loss/dup on break; 8 songs, правильные источники/цены/цвета; пользовательские фото/лицензированные tracks ожидают предоставления. |
| ADV | 159 ID/title/frame/hidden/conditions | Exact deleted IDs, no fabricated client command or duplicate award; финал 13 выполненных групп + dragon; персональное поздравление контент не дан. |
| CLIENT | Two-player client+dedicated server | Blur/keys/UI, custom models/renders/animations, sounds, pose sync, no client-only class loading on server, accessibility at multiple resolutions. |
| SAVE | Stop/restart, reload resource packs, disconnect during bet/cooldown | Exactly-once settle, persistent cooldown, ownership, no duplicate spawn/resource failures, no save corruption. |

### 15 stand effects: evidence required

1. The World: mobs, arrows, falling block, TNT and other players pause exactly 5s; resume prior simulation.
2. King Crimson: visible forecast, skipped interval avoids damage.
3. Killer Queen: any item set as bomb; remote detonation consumes correct tagged item, no grief via unintended block destruction.
4. Bites the Dust: 60s position, HP, inventory rollback safely without duplicating dropped/placed/consumed inventory.
5. Crazy Diamond: restore destroyed construction, repair, heal only OTHER players.
6. Gold Experience: transform inanimate blocks into random animals/plants.
7. The Hand: erase local space, pull mobs and short self movement.
8. Heaven's Door: book UI, read characteristics, modify allowed creature behaviour.
9. Made in Heaven: day cycle, crop growth, smelting and entity movement.
10. Sticky Fingers: create actual zipper marker and pass through wall.
11. Moody Blues: replay another player's past actions at location, not only owner's trajectory.
12. Paisley Park: route on phone to target structure/item.
13. Harvest: small entities collect dropped items and money.
14. Pearl Jam: cooked food transformed into healing food with side effects.
15. Wonder of U: accidents only against actual pursuers; no arbitrary nearby damage.

Before delivery: record test commit SHA, exact output per test, artifacts, and explicitly unresolved limitations. Do not equate static code with end-to-end.

Клиент: перед запуском установить GeckoLib 5.2.2. Без авторской геометрии/текстур проверить vanilla fallback без краша. Затем временный synthetic geo+animation+texture для одного согласованного ID, reload ресурсов, анимации босса/стенда/gestures, отдельный сервер без client classes. Не подменять отсутствие авторских ресурсов тестовыми файлами в релизе.

Вторая итерация клиента: позднее получение повторного serial жеста не перезапускает анимацию; таймаут clear; позы 0–2 через remappable колесо, отмена, death/world swap; HUD active/cooldown; стена режет визуал stand; mouse drag новый stroke не соединяется со старым, repeated cell не шлёт пакет, Shift line. Эти визуальные сценарии требуют клиента или отдельного автоматизированного client harness.

- GT-21 `drinksPersistDeadlineAndTeaTransitionUsesServerClock`: server-clock drink deadlines, alive/death copy, pending tea boost transition, poison removal and exact expiry.

## Вторая приёмка и новые регрессии v3

Подтверждён commit `77beb15eec1e99fd06e586729f21a6b74f83df80`, Actions run 51819161775/job160201795230: `build` 55s, isolated dedicated server 20s, все 22 required tests passed (21 модовый + 1 framework), 1017 package checks/0 failures, 8 отсутствующих лицензированных OGG. Artifact 17861302029, 781210 bytes, SHA-256 ZIP 2368b28c239fc680b17c8a71219dff11fb9f054b475c6680f49abb5564fcb4cc. Предыдущие три падения fix исключительно test fixture: vanilla mock был неизменно creative/non-spectator; фактический connected ServerPlayer и assert game mode разрешили все три без ослабления тестов.

| ID | Проверка | Ожидается |
|---|---|---|
| GT-22 | actualFinishedEmbroideryMetadataUsesGridAndServerAuthor | Пустая не завершается; 256 ячеек/цвет 1–16, реальная метадата по grid, 32 Unicode codepoints, имя/UUID, время, title/lore, никаких переносимых thread bank/произвольных компонентов, finished нельзя завершить второй раз. |
| GT-23 | brewedOwnershipRequiresBothActualRecipeStagesAndOneCredit | Четыре действительных vanilla brewing цепочки; одна стадия или разные owner не дают личную ачивку; rightful owner одноразовый; магазинный напиток не засчитывается, 18 только все четыре; changed count invalidates immutable snapshot. |
| GT-24 | pendingBossSpawnPersistsAndConsumesExactlyOneTicket | Реальный spawn без loaded candidate не force-load; +1 persistent очередь, независимость, COPY_FROM, успешное потребление по одному и отказ повторного. |
| GT-25 | zipperSnapshotAndReplayWindowAreBoundedAndOwnerScoped | Фактический codec roundtrip, bounded geometry, две близкие стороны, player-scoped marker, очистка; непрерывное chronological replay ≤128, anchor и один actor. |

GT-22–25 пока не исполнены на точном v3 commit; `CLIENT-QA.md` отдельно описывает официальный Fabric 1.21.8 integrated client smoke (world creation, renderer fallback, actual key/input/server round trip, pixel HUD assertion, screens and screenshot artifacts). Снимки не заменяют проверку пользовательской геометрии, анимаций, оригинальных картин и лицензированной музыки.
