# PHCore Launcher API — персонажи для лаунчера

Маленький HTTP API **только для чтения** на игровом сервере (PL-1). Через него Phystenia API / лаунчер получает персонажей аккаунта. Изменять ничего нельзя.

Наружу не отдаётся ничего, что выдаёт персонажа в мире: измерение, координаты, инвентарь.

## Настройка (на сервере)

Файл `config/phcore-launcher-api.properties`. Если файла нет, мод создаст его сам с `enabled=false`.

```properties
enabled=true
bind=0.0.0.0
port=25590
token=
```

- **Токен.** Задаётся переменной окружения `PHCORE_API_TOKEN`: в Pterodactyl — префиксом в startup command, так же как `NTTS_TOKEN`. Можно и в `token=`, но тогда файл нельзя класть в git. Без токена длиной от 16 символов API **не запускается**.
- **Порт.** На Pterodactyl порт (например 25590) нужно добавить в allocations сервера, иначе снаружи он недоступен. Если API нужен только бэкенду, лучше закрыть порт фаерволом для всех, кроме DE-1.
- **Где работает.** Только на выделенном сервере. В одиночной игре API не стартует.
- **Как проверить.** В логе сервера должна появиться строка `[LauncherApi] listening on <bind>:<port>`.

## Авторизация

Каждый запрос должен нести заголовок:

```
Authorization: Bearer <token>
```

Без него или с неверным токеном сервер отвечает `401 {"error":"unauthorized"}`.

**Токен знает только бэкенд.** Лаунчер ходит к своему бэкенду, а не к PL-1 напрямую: токен в лаунчере вытащили бы из клиента.

## Эндпоинты

Все ответы в JSON (`application/json; charset=utf-8`), кроме PNG-скина. Поддерживается только метод GET, остальные дают `405`. Отсутствующие значения приходят как `null`.

### `GET /v1/health`

```json
{"ok": true, "online": 3}
```

`online` — сколько игроков на сервере. Если сервер занят (не ответил за 3 с), будет `-1`.

### `GET /v1/accounts/{accountUuid}/characters`

`accountUuid` — UUID аккаунта Minecraft (из authlib / Phystenia API), с дефисами.

```json
{
  "account": "57634495-e749-41ca-9237-5b6d504b0f2a",
  "online": false,
  "current": "11111111-2222-3333-4444-555555555555",
  "max": 3,
  "characters": [
    {
      "id": "11111111-2222-3333-4444-555555555555",
      "name": "Тест Тестович",
      "look": "miqote/base/black",
      "female": true,
      "bust": 2,
      "static": 5,
      "staticLabel": "#5",
      "created": 1763500000000,
      "lastPlayed": 1763600000000,
      "current": true,
      "playing": false,
      "skin": {"model": "slim", "url": "/v1/accounts/.../characters/.../skin.png"},
      "appearance": {
        "race": "miqote",
        "variant": "base",
        "color": "black",
        "female": true,
        "bust": 2,
        "modelUrl": "/v1/races/miqote/base/black/model.json",
        "textures": {
          "0": "/v1/races/textures/miqote/skin_black.png"
        }
      }
    }
  ]
}
```

| Поле | Смысл |
|---|---|
| `online` | Аккаунт сейчас на сервере |
| `current` | Персонаж в игре сейчас, а если игрок не в сети — последний сыгранный. Именно в него игрок попадёт при входе: сменить персонажа можно только на алтаре |
| `max` | Сколько персонажей можно иметь на аккаунт |
| `look` | Облик расы, как его хранит мод: `"race/variant/color"` или `""` для человека |
| `female` / `bust` | Пол и размер фигуры (0…4) для модели |
| `static` / `staticLabel` | Номер статика персонажа (`#N`) или `null` |
| `created` / `lastPlayed` | Время в мс Unix |
| `current` / `playing` | У персонажа: этот ли текущий / играет ли им кто-то прямо сейчас |
| `skin` | Свой скин персонажа: `model` — `classic` или `slim`, `url` — путь на этом же API. `null` — у персонажа скин аккаунта |
| `appearance` | Разобранный облик: `race` (`"human"` или id расы), `variant` / `color` (`null` для человека), `female`, `bust` (0…4), `modelUrl` (путь к готовой модели или `null` для человека), `textures` (словарь `ключ -> url` текстур модели) |

Ошибки:
- `400 {"error":"bad_account"}` — UUID кривой;
- `404 {"error":"unknown_account"}` — аккаунт ни разу не заходил на сервер;
- `503 {"error":"server_busy"}` — сервер не ответил за 3 с.

### `GET /v1/accounts/{accountUuid}/characters/{characterId}/skin.png`

PNG скина персонажа, 64×64. `404 {"error":"no_skin"}`, если у персонажа скин аккаунта или такого персонажа нет.

### `GET /v1/races`

Каталог рас, вариантов ушей/рогов, цветов с русскими названиями из локализации мода и параметрами фигуры `bust` (масштаб по индексам 0…4). Кешируется (`Cache-Control: public, max-age=86400`).

### `GET /v1/races/{race}/{variant}/{color}/model.json`

Самодостаточная 3D-модель ушей/рогов для выбранного облика:
- `parent` уже развёрнут в `elements`, `display` и `textures`;
- ссылки в `textures` переписаны на пути `/v1/races/textures/{race}/{file}.png`;
- нестандартное поле `phcore:rotation` (`{"origin":[x,y,z], "x":deg, "y":deg, "z":deg}`) задаёт трёхосевой поворот элемента;
- `display.head` задаёт смещение/масштаб крепления к голове игрока.

Ошибка: `404 {"error":"unknown_look"}`.

### `GET /v1/races/textures/{race}/{file}.png`

PNG-текстура расы. Ошибка: `404 {"error":"no_texture"}`.

## Как лучше встроить

1. Phystenia API (DE-1) держит токен и ходит на `http://<PL-1>:25590/v1/...`.
2. Phystenia API отдаёт лаунчеру персонажей **только того аккаунта, который вошёл**. Свой эндпоинт под сессией лаунчера, например `GET /me/characters`, проксирует ответ и подменяет `skin.url` на свой адрес.
3. Кешировать на 10–30 с: каждый запрос выполняется в главном потоке сервера.
