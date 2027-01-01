# Waymark

[![Build and test](https://github.com/Crazerium/Waymark/actions/workflows/build-and-test.yml/badge.svg?branch=main)](https://github.com/Crazerium/Waymark/actions/workflows/build-and-test.yml) · [Русский](README.ru.md) · [Releases](https://github.com/Crazerium/Waymark/releases) · [Development builds](https://github.com/Crazerium/Waymark/actions/workflows/build-and-test.yml?query=branch%3Amain+is%3Asuccess)

**Waymark** is a quest book for **Minecraft 1.7.10** built for **GT New Horizons**. Draw a progression map in game, follow quests on a movable HUD and count items and fluids in your team's Applied Energistics 2 network.

## Get started

1. Download the Waymark JAR from [Releases](https://github.com/Crazerium/Waymark/releases) or open a successful [main build](https://github.com/Crazerium/Waymark/actions/workflows/build-and-test.yml?query=branch%3Amain+is%3Asuccess) and download the JAR under **Artifacts** while signed in to GitHub.
2. Place the same JAR in `mods/` on the client and server. Waymark targets Forge **10.13.4.1614**. ServerUtilities, NotEnoughItems and Applied Energistics 2 are optional.
3. Press **L** to open the book. You can also craft a Quest Book with a book and a compass in any arrangement. Starting with an empty book? Enable **Edit** and right-click the chapter list to create your first chapter.

## Playing through a book

Collapse chapter groups, search across chapters and jump from a result to its position on the map. Pin up to **six quests** to see individual task counts, progress bars and linked ME stock. Ordinary quests leave the HUD on completion. Repeatable quests stay pinned for the next cycle.

| In the quest book | Action |
| --- | --- |
| **Ctrl+F** | Search within **All**, **Available** (including quests in progress), **In progress**, **Rewards** (unclaimed), or **Pinned**. Click to locate a quest or right-click to open its card. |
| **Right-click a quest** or click its star | Pin or unpin it in play mode. |
| **Ctrl+T** in play mode | Jump to a pinned quest or change the HUD settings. |
| **HUD position and size** | Drag the live preview and scroll to scale it from 50% to 200%. Enter saves, Esc cancels. |
| **R** or **U** over an item | Look up recipes or uses with NEI. |

**Team play.** ServerUtilities teams share quest progress. Rewards can be personal or shared. **Claim all** collects rewards that require no choice. A kit reward lets you pick one complete set of items from up to three options.

**ME storage.** With AE2 and ServerUtilities claims enabled, sneak-right-click an ME device in a chunk your team owns while holding the Quest Book. Detection tasks count inventory and linked storage together. For hand-ins the HUD shows stock separately from what you have submitted. Click the task icon to submit resources. Waymark takes what it can from your inventory first, then requests the remainder from the network. Shift-click the ME button in the book to unlink.

## Designing a quest map

Editing requires permission level 2 for `/waymark`. Right-click empty map space to create a quest. For example, create an iron ingot quest and a furnace quest, then **Ctrl+drag from the ingot to the furnace** to make the first a prerequisite for the second. Repeat the gesture to remove the link.

| In edit mode | Action |
| --- | --- |
| **Ctrl+I** with NEI | Drag an item from the catalog onto the map. Scroll while dragging to set the quantity. |
| **Ctrl+click** or **Ctrl+drag** from empty space | Select individual quests or a rectangle. Drag the selection to move it. |
| **Ctrl+E** / **Ctrl+L** / **Ctrl+G** | Edit, align or frame the selection. |
| **Ctrl+C** / **Ctrl+V** | Copy a quest branch and paste it at the cursor. |
| **Ctrl+T** / **Ctrl+Shift+C** | Place a saved template or sample a quest's style for the brush. |
| **Ctrl+B** | Arrange background layers. Right-click the map to add pictures, labels and decorations. |
| **Ctrl+Z** / **Ctrl+Y** | Undo or redo an edit. |
| **Ctrl+Shift+F** or **right-click the magnifying glass** | Check quests across all chapters in the editor. |

**Check book** groups issues by quest. Red rows flag problems such as unknown task types, missing items or invalid rewards. Yellow rows highlight missing prerequisites, dependency cycles and quests without tasks. Check these against your intended progression. A quest completed by another quest's reward can have no tasks. Hover for details, click to locate the quest or right-click to open its card. Checking the book does not change quests or progress.

Right-click quests and connections to customize node shapes, borders, line paths, colors and thickness. Use optional tasks, prerequisites and repeat cooldowns to organize progression. Built-in objectives cover items, fluids, crafting, smelting, kills, locations and manual checkmarks. Rewards include items, XP, commands, choices, kits and completion of another quest.

**Server metrics.** Integrations can call [`ServerProgress.onMetric(UUID owner, String metric, long amount)`](src/main/java/com/crazerium/waymark/server/ServerProgress.java) for an online player. Give a metric task the same key and choose a running total or the highest reported value. For example, a generator could report energy produced per interval or its peak output.

## Books, servers and migration

| Location | Contents |
| --- | --- |
| `config/waymark/` | `book.json`, chapter files in `chapters/` and images in `images/`. |
| `config/waymark/dedicated/` | Optional server-owned book selected at dedicated server startup. Keep it out of client packs. |
| `<world>/waymark/progress/` | Saved progress by team UUID. Back this up alongside the book. |
| `config/waymark-client.cfg` and `config/waymark-templates.json` | Personal settings, tracked quests and local templates. |

For a [dedicated server book](docs/dedicated-books.md), regular players receive chapter details and quest cards as their team unlocks them. Trusted editors receive the full book. Use `/waymark info` to check the loaded book and `/waymark reload` after editing files in the active directory.

### Importing BetterQuesting 3

1. Back up the current book and world. Put the BetterQuesting definitions in `config/betterquesting/DefaultQuests/` with their `Quests/` and `QuestLines/` folders.
2. Run `/waymark import_bq` to preview counts and warnings without changing the book.
3. Run `/waymark import_bq confirm` to **replace the active book**. Waymark moves the existing directory to a timestamped backup. Review `import_report.txt` in the new book directory for unsupported tasks and rewards.

The importer converts quest definitions. It does not transfer BetterQuesting player progress.

## Building from source

Use **JDK 25** and the included Gradle wrapper. Run `bash ./gradlew --no-configuration-cache build` on Linux or macOS, or `.\gradlew.bat --no-configuration-cache build` in PowerShell. Install `build/libs/waymark-<version>.jar`. The `-dev` and `-sources` files are for development.

[GitHub Actions](.github/workflows/build-and-test.yml) builds and tests pushes and pull requests targeting `main` or `master`. You can also start **Build and test** manually. Pushing a version tag such as `v1.2.0` or `1.2.0` publishes the tested JAR to Releases. Tags with a hyphen, such as `v1.2.0-rc.1`, create prereleases.

[GNU Lesser General Public License v3.0](LICENSE)
