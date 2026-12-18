# PROGRESS / Handoff

> **Вайбкодинг — наше всё!** ⚡

Краткое состояние проекта для продолжения работы (в т.ч. другой моделью).

## Проект

- Моды (Fabric, Minecraft **26.1.2**, Java **25**, версия 0.1.0), независимые папки:
  - `giga-structure/` — **Giga Structure**: типы миров Giga Bridge и Giga Columns;
  - `giga-corridor/` — **Giga Corridor**: бесконечный коридор-ловушка;
  - `giga-room/` — **Giga Room** (бывший Giga Light): бесконечная комната-ловушка,
    триггер — блок `gigaroom:purple_light`, измерение `gigaroom:void`.
- Репозиторий: https://github.com/Dakvas-S/minecraft-mod-starter (публичный)
- Локально: `C:\Users\dakva\Documents\minecraft-mod-starter`
- Тестовая установка Modrinth App: `Voxy (test for mods)` (Fabric 26.1.2, ~35 модов)
  - `%APPDATA%\ModrinthApp\profiles\Voxy (test for mods)`
  - моды: `...\mods`, миры: `...\saves`, логи: `...\logs\latest.log`
- Другая установка: `мод с керелом` (NeoForge 1.21.1) — там лежит `examplemod-1.0.0.jar`
  из проекта `C:\Users\dakva\Documents\supermod` (шаблон NeoForge MDK, друг ещё не добавил свой код).

## Сборка и установка

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot"
$env:PATH = "$env:JAVA_HOME\bin;" + $env:PATH
.\gradlew.bat build --no-daemon
```

- Jar: `build\libs\gigastructure-0.1.0.jar`
- Копировать в `...\profiles\Voxy (test for mods)\mods` (старые версии удалять)
- Fabric Loader в инстансе: **0.19.3**, Fabric API: **0.152.1+26.1.2**

## Типы миров

Оба типа — один и тот же океанский мир (noise settings: фиксированный океан,
`aquifers_enabled: false`, дно — градиент + шум, вода до y=63, все виды океана кроме
замороженных через inline multi_noise). Отличаются только фичей и `noise_settings`.

### Giga Bridge (`gigastructure:giga_bridge`, `noise_settings/giga_ocean.json`)

Бесконечный прямой мост вдоль X (`bridge/GigaBridgeFeature`):

- настил 411 блоков шириной (z −205..205), y=300..311, поверхность 312;
- 3 ряда круглых колонн (радиус 20, база/капиталь/флейтинг) с шагом 208;
- продольные арки пролётом 168 (пружина 227, подъём 46) и поперечные арки между рядами;
- случайный микс белых блоков (диорит, кальцит, гладкий кварц, кварцевый блок, белый бетон,
  ошкуренные бледный дуб/бревно) — сильный хеш по x,y,z;
- невидимые `minecraft:light` на всех открытых гранях, включая границы чанков.

### Giga Columns (`gigastructure:giga_columns`, `noise_settings/giga_columns.json`)

Тот же океан, но вместо моста — бесконечный потолок (`columns/GigaColumnsFeature`):

- потолок y=300..311 по всей площади;
- сетка круглых колонн с шагом 208 по X и Z, от дна океана до потолка;
- арки между колоннами в обеих плоскостях;
- тот же микс блоков и подсветка;
- спавн под потолком: платформа на y=63 в (124, 124), respawn data ставится в
  `ServerLifecycleEvents.SERVER_STARTED` на (124, 64, 124).

## Giga Room (`giga-room/`, id `gigaroom`)

Бесконечная комната-ловушка (`room/RoomReplicator`), аналог Giga Corridor:

- триггер — касание блока `gigaroom:purple_light` (`PurpleLightBlock.entityInside`);
  блок невидимый/неосязаемый, свет 15, для теста отрисовывается фиолетовой
  рамкой-моделью и имеет обводку выделения (`getShape` = полный куб);
- телепорт в пустое измерение `gigaroom:void` (flat, `the_void`, без фич/структур),
  затемнение экрана 30 тиков (`GigaRoomClient`);
- комната — интерьер 7×7×7 из воздуха, оболочка 1 блок: стены между
  сгенерированными комнатами — случайная фиолетовая палитра без шерсти (purpur_block,
  purpur_pillar, amethyst_block, purple_concrete, purple_terracotta,
  purple_glazed_terracotta, crying_obsidian), внешние грани и рёбра/углы — бедрок;
  сетка комнат с шагом 8;
- в каждой комнате 1–3 факела в случайных местах — на полу (`minecraft:torch`) или
  на стенах (`minecraft:wall_torch`), детерминированно по координатам комнаты; в
  стартовой комнате клетка спавна игрока свободна;
- при активации генерируются 7 комнат (центр + 6 соседей);
- расширение — триггер `PlayerBlockBreakEvents.AFTER` при разрушении блока в
  `gigaroom:void`: для затронутых комнат достраиваются недостающие 6 соседей,
  старые комнаты не перезаписываются (кроме превращения фронтального бедрока в
  каменную стену для прохода);
- на `y == getMinY()` и `y == getMaxY()` — бедрок;
- выход только смертью; очистка по `AFTER_DEATH`, `DISCONNECT`, fallback в тике
  измерения; чанк подгружается перед стиранием;
- подробности: `giga-room/PRINCIPLE.md`.

## Важные уроки

- `WorldGenRegion` не даёт писать за пределы текущего чанка — фича строит только свой срез.
- Нельзя читать heightmap после установки блоков: настил поднимает карту высот и «съедает» опоры/арки.
- Простой XOR-хеш давал диагональные полосы; нужен полноценный mix.
- Свет у границ чанков: проверять соседний чанк через `level.getBlockState`.
- Фичи привязываются к `noise_settings` через `generatorSettings().unwrapKey()`, чтобы не
  срабатывать в обычных мирах.
- В 26.1.2 `ServerLevel.setDefaultSpawnPos` нет: используется `server.setRespawnData(LevelData.RespawnData.of(...))`.

## Правила работы с пользователем

- Агент **сам ничего не запускает**: дописал мод → сказал «Готово» → пользователь запускает и тестирует.
- В мир агент не заходит.
- Тестовые миры после проверки удаляются в Корзину (оставлять только нужный).
- Мод должен быть совместим со всеми модами инстанса.

## Ветки и релизы

- `main` — актуальный код (Giga Structure + Giga Corridor + Giga Room);
- фичи — в коротких ветках `feature/...`, затем merge в `main` и удаление ветки;
- теги: `archive/test-block-1.0.0`, `bridge-v1.0`, `bridge-stable-1.0`.

## Полезное

- GitHub CLI установлен, авторизован как `Dakvas-S`.
- JDK 25: `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`,
  JDK 21: `...\jdk-21.0.13.10002-hotspot` (для NeoForge 1.21.1).
