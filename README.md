# Phystenia Modpack

Исходники сборки Phystenia: Minecraft **1.21.1**, NeoForge **21.1.262**.
Один репозиторий — одна правда для игрового сервера PL-1 и для лаунчера.

```text
common/   идёт И на сервер PL-1, И в лаунчер
client/   только игрокам (на PL-1 не едет)
server/   только PL-1 (в лаунчер не едет)
phcore/   (опционально) исходники самописного мода — пока не добавлены
explosion-optimizer/  исходники серверного мода оптимизации взрывов TNT (собирается в CI → server/mods)
licenses.json  реестр модов: файл, SHA-256, modId, версия, лицензия
```

| Комплект | Что входит |
| --- | --- |
| Клиент (лаунчер) | `common/*` + `client/*` |
| Сервер (PL-1) | `common/*` + `server/*` |

Если один и тот же путь есть и в `client/`, и в `server/` (например, `config/sophisticatedbackpacks-server.toml`),
значит у клиента и сервера разные версии файла. Файл в `common/` и одновременно в `client/`/`server/` недопустим.

## Сборка комплектов

```bash
python tools/assemble.py client dist/client   # папка для ZIP-импорта в админке
python tools/assemble.py server dist/server   # содержимое для /home/container на PL-1
python tools/assemble.py client dist/client.zip
```

`assemble.py` проверяет, что пути не конфликтуют и что SHA-256 модов совпадают с `licenses.json`.

## Правила

- **JAR и ZIP хранятся в Git LFS** (`.gitattributes`). Перед клонированием: `git lfs install`.
- **Секреты не коммитим.** `config/ntts.properties` в `.gitignore`; в репозитории лежат шаблоны
  `ntts.properties.example` с пустым `token=`. Настоящий токен задаётся на месте (или через `NTTS_TOKEN`).
- **Добавили или обновили мод** — обновите запись в `licenses.json`: `source` (страница загрузки),
  `license`, и `redistributionConfirmed: true` только после проверки, что лицензия разрешает распространение.
  Публикация в лаунчере требует подтверждения прав на каждый файл.
- Пустые папки (`defaultconfigs`, `kubejs`, `scripts`, `server/mods`) держатся файлами `.gitkeep`.

## Explosion Optimizer

Серверный мод: оптимизация массовых взрывов TNT и сглаживание подгрузки чанков при быстром полёте. В репозитории лежат только исходники (`explosion-optimizer/`),
готовый jar не коммитится. **Modpack Validate & Deploy** перед проверкой и выкаткой запускает
`tools/build_source_mods.sh`: собирает мод (JDK 21), кладёт jar в `server/mods` и дописывает запись в
`licenses.json` — только в рабочей копии CI. На PL-1 мод уезжает обычным деплоем: **`target: both`** (или тег `v*`). `pl1-only` годится только с той же
версией, что сейчас стоит у игроков в лаунчере, иначе `phystenia-integrity` отклонит вход (`Release mismatch`).
Игрокам мод ставить не нужно.

Локально для полного серверного комплекта: `bash tools/build_source_mods.sh`, затем `python tools/assemble.py server dist/server`
(скрипт меняет `licenses.json` в рабочей копии — эти изменения не коммитим).

## Происхождение

Первичный импорт 17.11.2026: клиент — `ph1.rar`, сервер — `ph2.gz` (tar).
Файлы, одинаковые с точностью до CRLF, вынесены в `common/`.
`phcore-1.0.0.jar` различался (клиентская сборка новее) — в `common/mods` взята клиентская; на PL-1 её нужно обновить.
Не импортированы личные и служебные файлы: Litematica/Axiom/Xaero-карты, кэши voicechat, `sodium-fingerprint.json`,
`*.bak`, логи и отладочные шейдеры.
