# Надя: клиентская приёмка Fabric 1.21.8

База проверенного сервера: 77beb15eec1e99fd06e586729f21a6b74f83df80, 22 required GameTests, 1017 package checks/0 failures, 8 отсутствующих лицензированных OGG. **Серверные тесты не проверяют реальное окно Minecraft.**

Официальное API: [Fabric test setup 1.21.8](https://docs.fabricmc.net/1.21.8/develop/automatic-testing#game-tests), [Loom test DSL](https://docs.fabricmc.net/1.21.8/develop/loom/fabric-api#tests), [исходники ClientGameTestContext ветки 1.21.8](https://github.com/FabricMC/fabric/blob/1.21.8/fabric-client-gametest-api-v1/src/client/java/net/fabricmc/fabric/api/client/gametest/v1/context/ClientGameTestContext.java). Метод `runTest` запускается отдельной тестовой системой, использующей настоящий клиент и интегрированный локальный сервер. Нет входа в аккаунт и подключения к настоящему серверу проекта.

## Интеграция (изолированный патч, не исполнялся)

Скопировать `client-smoke.gradle`, каталог `src/gametest` и точечные дополнения к `build.gradle` и `.github/workflows/build.yml`; не копировать каталог `base`. Новый тестовый mod ID `nadyamod_client_test` и entrypoint создаются только для запуска с `-PnadyaClientSmoke`, не входят в окончательный mod JAR. Существующий dedicated test и пакетный валидатор не изменяются; артефакт JAR сохраняется перед client step. На том же официальном Ubuntu hosted runner Xvfb + software OpenGL; последовательно, без нового/платного runner. Не включается принятие EULA для выделенного сервера: тест только singleplayer. Лимит client step 8 минут.

```bash
# Linux desktop с дисплеем
./gradlew -PnadyaClientSmoke runClientGameTest --no-daemon --no-configuration-cache
# Linux headless CI
LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a ./gradlew -PnadyaClientSmoke runClientGameTest --no-daemon --no-configuration-cache
```

Windows: `gradlew.bat -PnadyaClientSmoke runClientGameTest --no-daemon --no-configuration-cache`.

## Автоматические сценарии

1. Создание отдельного стабильного мира, загрузка чанков и реальный клиентский renderer. Очки надеты, blur снят.
2. Синхронизация NoAI козла с именем «Дикий кабан». При отсутствии `textures/entity/wild_boar.png` проверяется, что GeckoLib не создаёт невалидный renderer, диспетчер использует GoatRenderer. Если авторская текстура позже появится, отсутствие art не утверждается; тест по-прежнему проверяет выбранный renderer и живой кадр.
3. Реальная клавиша R, S2C состояние стенда, scoreboard кортизола 42, Z запускает действие и видимую перезарядку. Снимок framebuffer проверяет цвета заполненных/пустых сегментов HUD в нижней области, не только модель данных.
4. Реальная клавиша ] открывает pose wheel. Снимок экрана, вызов существующей Button.onPress в render thread, подтверждение пакета и server PlayerPose.posing, остановка.
5. Физический предмет в серверном инвентаре, синхронизация mainhand, фактическое ПКМ открывает экран телефона, нажимается существующая кнопка «Бинарные опционы». Снимок.
6. Физический предмет «embroidery», ПКМ и настоящий экран «Вышивание», снимок, закрытие.

Критерий: exact commit CI лог `NADYA_CLIENT_SMOKE_PASSED`, завершение task success, PNG-снимки и `ClientSmokeEvidence`. Само наличие Java-кода, загруженного JAR либо скриншота без пройденных assertions не является подтверждением всех сценариев. Если CI падает из-за инфраструктуры, не выдавать dedicated зелёный результат за client smoke. Этот тест пока не компилировался/не исполнялся; нужно проверить на штатном CI.

## Ручная приёмка после установки собственного арта

Fabric Loader + API + GeckoLib 5.2.2, новый тестовый мир, никаких личных аккаунтов и производственного сервера. Проверить F3+T reload и отсутствие розово-чёрных ошибок; реальную модель каждого NPC/босса/15 стендов, ID и animation names, визуальные состояния idle/walk/run/summon/use/dismiss; real third-person pose/другая persona; 2–3 игрока, позднее подключение/отключение/мир, видимость и стенки. Визуально открыть/закрыть phone/shop/embroidery, actual drag/erase/Shift line, HUD в разных GUI scales и размерах монитора. Авторские PNG картин/моделей/лицензированные OGG добавить по `geckolib-renderer-contract.md`; они не подменены тестовыми файлами. Без этих ресурсов нельзя подтвердить их художественное качество, геометрию, анимацию и воспроизведение.
