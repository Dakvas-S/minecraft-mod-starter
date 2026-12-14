# PROGRESS / Handoff

Краткое состояние проекта для продолжения работы (в т.ч. другой моделью).

## Проект

- Мод: **Giga Structure** (Fabric, Minecraft **26.1.2**, Java **25**)
- Репозиторий: https://github.com/Dakvas-S/minecraft-mod-starter
- Локально: `C:\Users\dakva\Documents\minecraft-mod-starter`
- Тестовая установка Modrinth App: `Voxy (test for mods)` (Fabric 26.1.2, ~35 модов)
  - `%APPDATA%\ModrinthApp\profiles\Voxy (test for mods)`
  - моды: `...\mods`, миры: `...\saves`, логи: `...\logs\latest.log`

## Сборка и установка

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot"
$env:PATH = "$env:JAVA_HOME\bin;" + $env:PATH
.\gradlew.bat build --no-daemon
```

- Jar: `build\libs\gigastructure-0.1.0.jar`
- Копировать в `...\profiles\Voxy (test for mods)\mods` (старые версии удалять)
- Fabric Loader в инстансе: **0.19.3**, Fabric API: **0.152.1+26.1.2**

## Ветки

- `main` — каркас Giga Structure (структуры-заглушки, README)
- `feature/giga-bridge` — тип мира «Giga Bridge» (текущая работа)
- тег `archive/test-block-1.0.0` — тестовый мод Test Block (jar `testblock-1.0.0.jar` остаётся в mods)

## Что уже работает (feature/giga-bridge)

Тип мира **Giga Bridge** в меню создания мира (вкладка «Мир» → «Тип мира»):

- `data/gigastructure/worldgen/world_preset/giga_bridge.json`
  - overworld: noise generator, `settings: gigastructure:giga_ocean`
  - biome_source: `minecraft:multi_noise` с **инлайн-списком 16 точек** — все океаны, кроме замороженных
    (warm / lukewarm / normal / cold + deep-варианты). Параметры сняты из игры дампом.
  - nether/end — ванильные
- `data/gigastructure/worldgen/noise_settings/giga_ocean.json`
  - копия vanilla overworld, `aquifers_enabled: false`
  - `final_density` / `preliminary_surface_level` = градиент (1.0 @ y18 → -1.0 @ y62)
    + 2D-шум (`continentalness` xz 1.6, амплитуда 0.5), мелкий шум (`surface` xz 2.5, 0.18)
    + 3D `base_3d_noise` (0.10)
  - результат: естественное холмистое дно, вода до y=63, пещеры/каньоны от карверов, морские структуры
  - `data/minecraft/tags/worldgen/world_preset/normal.json` добавляет пресет в список
  - Перевод: `generator.gigastructure.giga_bridge` (en/ru)

Проверено пользователем: генерация морская, деревень нет, биом океана, структуры и пещеры есть.

Замечания:
- В survival спавн под водой → игрок тонет; для тестов создавать мир в **креативе**.
- Глубоководные варианты проявляются в основном в понижениях дна.

## Правила работы с пользователем

- Агент **не заходит в мир** — только запускает игру (Modrinth → Play); тестирует пользователь.
- Тестовые миры после проверки удаляются (в Корзину).
- Мод должен быть совместим со всеми модами инстанса.

## Мост (Giga Bridge) — стабильная версия

Бесконечный прямой арочный мост вдоль оси X (`com.dakvas.gigastructure.bridge.GigaBridgeFeature`):

- настил **125 блоков** шириной (z = -62..62), верх на y≈122, поверхность моря y=63;
- **опоры** толщиной 24 блока вдоль X, от дна до настила, с базой, капителью и вертикальным флейтингом;
- **арки** пролётом 96, радиус 48, пружина y=70, замковый камень;
- спандрели заполнены до настила; под аркой — открытый пролёт;
- парапет из кварца с карнизом и столбами, карниз выступает за край (z=±63);
- **случайный микс** белых блоков (полированный диорит, кальцит, гладкий кварц, кварцевый блок,
  белый бетон, ошкуренные бледный дуб/бревно) — сильный хеш по x,y,z;
- невидимые `minecraft:light` над проезжей частью — мобы не спавнятся;
- фича регистрируется только для world type `gigastructure:giga_ocean` и ставится в океанские биомы
  (`TOP_LAYER_MODIFICATION`), пишет только свой чанк; высота дна читается **до** постройки.

### Важные уроки

- `WorldGenRegion` не даёт писать за пределы текущего чанка — фича должна строить только свою часть.
- Нельзя читать heightmap после установки блоков: настил поднимает карту высот и «съедает» опоры/арки.
- Простой XOR-хеш давал диагональные полосы; нужен полноценный mix.

## Дальше

- Пользователь опишет, как строить «гига мост» (мост через мир).
- Логичное продолжение: структуры/фичи поверх океана, регистрация собственных структур, команды, конфиг.

## Полезное

- Git: `git switch feature/giga-bridge`, коммиты и push в origin.
- GitHub CLI установлен, авторизован как `Dakvas-S`.
- Java 25: `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`.
