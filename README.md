# Phystenia Modpack

Исходники сборки Phystenia: Minecraft **1.21.1**, NeoForge **21.1.248**.
Один репозиторий — одна правда для игрового сервера PL-1 и для лаунчера.

```text
common/   идёт И на сервер PL-1, И в лаунчер
client/   только игрокам (на PL-1 не едет)
server/   только PL-1 (в лаунчер не едет)
phcore/   (опционально) исходники самописного мода — пока не добавлены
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

## Происхождение

Первичный импорт 17.11.2026: клиент — `ph1.rar`, сервер — `ph2.gz` (tar).
Файлы, одинаковые с точностью до CRLF, вынесены в `common/`.
`phcore-1.0.0.jar` различался (клиентская сборка новее) — в `common/mods` взята клиентская; на PL-1 её нужно обновить.
Не импортированы личные и служебные файлы: Litematica/Axiom/Xaero-карты, кэши voicechat, `sodium-fingerprint.json`,
`*.bak`, логи и отладочные шейдеры.
