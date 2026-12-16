# Gienek Slayer Helper

A RuneLite plugin for OSRS slayer task tracking by Gienek z Pobitna.

## Features

- **Task sync** — detects your slayer task, remaining kills, location, and slayer master automatically from game varps
- **Current Task panel** — task name, kills/remaining counters, master, and a monster image (local sprites with OSRS Wiki fallback, works for manual tasks too)
- **Monster Info** — combat stats, attack bonuses, slayer level/XP, weakness, attack style, required items, and locations — merged from a bundled database, manual overrides, and live OSRS Wiki data
- **Task Loot tracker** — records drops from task monsters with live Grand Exchange prices, grouped per monster, with full task history (expandable) persisted across sessions
- **Slayer XP tracker** — session XP and rolling XP/hr rate, shown in the panel and the screen overlay
- **Set Task manually** — custom task name/total for off-task grinding
- **NPC "Set as current task"** — right-click any attackable NPC to track it as your current task (your real task takes over again once its kill counter changes)
- **Tile highlight** — optional highlight on tiles under task monsters
- **Sounds** — horn on logo click, fanfare on task completion
- **OSRS Wiki + Item Search** — built-in wiki search and GE item lookup with icons

## Credits

- Monster images in `src/main/resources/images/monsters/` are taken from the [Slayer Helper](https://github.com/adrocic/slayer-helper) plugin by adrocic (BSD 2-Clause License).
- Monster stats are derived from the OSRS game cache; supplementary info and images are fetched from the [OSRS Wiki](https://oldschool.runescape.wiki) API at runtime.
- Sound effects are user-provided audio files.

## Development

```
./gradlew build
./gradlew test
```

Requires JDK 11+ and the RuneLite client artifact from `https://repo.runelite.net`.
