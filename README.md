# Gienek Slayer Helper

A feature-rich slayer assistant for [RuneLite](https://runelite.net) — by **Gienek z Pobitna**.

![Gienek Slayer Helper panel](docs/panel-top.png)

## Features

- **Automatic task sync** — task name, kill counter, location and slayer master are read straight from the game, no manual input needed
- **Screen overlay** — live kills/remaining, session Slayer XP and rolling XP/hr rate
- **Monster info card** — combat stats, attack/strength/defence/magic/range bonuses, slayer level & XP, weakness, attack style, required items and locations
- **Monster images** — local sprite for your task mob with automatic OSRS Wiki fallback
- **Task loot tracker** — records drops from task monsters with live Grand Exchange prices, grouped per monster, full task history persisted across sessions
- **Grand Exchange item search** — quick item lookup with icons, links to prices.runescape.wiki
- **OSRS Wiki search** — in-panel wiki search with direct page links
- **NPC "Set as current task"** — right-click any attackable NPC to track it (your real task takes over automatically once its counter changes)
- **Tile highlight** — optional highlight on tiles under task monsters
- **Sounds** — horn jingle on logo click, fanfare when your task completes
- **Manual task mode** — set a custom task for off-task grinding

![Task loot tracking](docs/panel-loot.png)

## How it works

Everything is passive — the plugin reads game state (varps, NPC loot events, XP drops) and public read-only APIs ([OSRS Wiki](https://oldschool.runescape.wiki), [prices.runescape.wiki](https://prices.runescape.wiki)). **No player data is collected or transmitted.**

## Installation

Available on the [RuneLite Plugin Hub](https://github.com/runelite/plugin-hub) — search for **Gienek Slayer Helper**.

## Development

```
./gradlew build
./gradlew test
./gradlew run   # launches the dev client with this plugin loaded
```

Requires JDK 11+ and the RuneLite client artifact from `https://repo.runelite.net`.

## Credits

- Monster images in `src/main/resources/images/monsters/` are taken from the [Slayer Helper](https://github.com/adrocic/slayer-helper) plugin by **adrocic** (BSD 2-Clause License)
- Monster stats are derived from the OSRS game cache; supplementary info and images are fetched from the [OSRS Wiki](https://oldschool.runescape.wiki) API at runtime
- Sound effects are user-provided audio files

## License

BSD 2-Clause — see [LICENSE](LICENSE)
