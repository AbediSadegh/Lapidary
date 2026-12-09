# Lapidary

A gem-trading, engine-building card game written in Java 27 with JavaFX. Play against computer
opponents, hot-seat on one screen, or over your local network.

Two games are included, each with its expansions:

- **Classic** (2–4 players), with any combination of four modules:
  *Cities* and *Trading Posts* (the Silk Road box), *The Orient* and *Strongholds* (the Sun Never
  Sets box).
- **Duel** (2 players), with or without *The Counterfeiters*.

The rules follow the published rulebooks (see *How to play* in the game, one page per game and
module). The classic game's 90 development cards and 10 nobles, and the five trading posts,
match the published game. The name, artwork and card names are original. Components whose
full lists are not in the rulebooks are our own designs built to the rulebooks' structure: the
Orient cards, the city tiles (which carry the seven published city names), the extra noble of each
expansion box, and everything in the duel and the Counterfeiters.

## Requirements

- Windows, macOS (Intel or Apple silicon) or Linux (x64 or ARM)
- JDK 27 (for example `sdk install java 27.0.0.0+35-tem` with SDKMAN)
- Gradle 9.9 (the included `./gradlew` wrapper downloads it if needed; use `gradlew.bat` on Windows)

JavaFX is fetched from Maven Central by the build for your operating system. Music and sound use
the Java sound API, so they work on every platform with no extra libraries; on a machine without a
sound device the game simply stays silent.

## Run

```bash
./gradlew run
```

Or build a standalone distribution with start scripts for Unix and Windows in
`build/install/lapidary/bin`:

```bash
./gradlew installDist
```

The distribution contains JavaFX for the platform that built it. To build one for another
platform, name it (`win`, `mac`, `mac-aarch64`, `linux` or `linux-aarch64`):

```bash
./gradlew distZip -PjavafxPlatform=win
```

## Native application and installers

`jpackage` builds an application with its own Java runtime and the game's icon, so players need
nothing installed. It packages for the system it runs on, so run it on each platform you want:

```bash
./gradlew jpackage
```

That makes `build/jpackage/Lapidary`, a ready-to-run folder. For an installer, add
`-PinstallerType=` with `msi` or `exe` on Windows (needs the WiX toolset), `dmg` or `pkg` on
macOS, and `deb` or `rpm` on Linux.

The icon is drawn in code (`AppIcon`); `./gradlew icons` regenerates `src/packaging/lapidary.png`,
`.ico` and `.icns` after a change.

## Test

```bash
./gradlew test
```

## Playing

- **Play on this computer**: choose Classic (tick any modules) or Duel (optionally with the
  Counterfeiters), then the seats: each a human or a computer player (Easy, Normal, Hard).
  Several humans share the screen; a curtain hides the next player's reserved cards between turns.
- **Host a LAN game**: choose the game and the seats (network players or computer players), share
  the address shown, and press *Start* once everyone has joined. Joining players see the game chosen. Uses TCP port 47810 (another free port if it
  is taken) and UDP port 47811 for discovery; allow them through your firewall.
- **Join a LAN game**: *Search the network* lists hosted games, or type the host's address.
- **Resume your game**: games on this computer are saved after every move. Leave one, or close
  the program, and the menu offers to resume it exactly where it was. Starting a new game asks
  before replacing it; finished games are removed.
- **Settings**: master, music and effect volumes, mute, full screen, animation speed (full, fast
  or off), the table's felt colour, how quickly computer players move, and whether affordable cards
  are outlined. Changes apply at once and are remembered.
- **Statistics**: games played and won, best score, fastest win and winning streaks for the classic
  game and the duel. Games count when one person plays at this computer.

The music is composed while it plays, in a different mood for the menus, the classic table and
the duel, so it never loops; every sound effect is synthesized too, with small variations each time.

Shortcuts: **M** mutes or unmutes, **F11** (Control-Command-F on macOS) toggles full screen,
**Escape** closes a card's choices or clears the selected gems.

On your turn: click gems in the bank (click a selected gem again to take two), then *Take gems*.
Click a card to buy or reserve it, double-click to buy at once, click a deck to reserve its top
card blind, and click one of your reserved cards to buy it. Affordable cards are outlined in green.
With the modules, any extra decision (a copied colour, a free card, a stronghold, a trading post,
a conquest) is asked for in a short dialog after you choose your action.

In the duel, click tokens on the board to pick a line and press *Take*; click a gold token and then
a card or deck to reserve; click a card to buy or reserve it. Privileges, refilling the board,
end-of-turn counterfeiter powers and royal choices appear as buttons and prompts in the action panel.

## Rules summary (classic)

| | |
|---|---|
| Tokens per colour | 4 (2 players), 5 (3 players), 7 (4 players); always 5 Gold |
| Patrons | players + 1, worth 3 points each |
| Actions | take 3 different gems; take 2 of one colour if 4+ are in the pile; reserve a card (+1 Gold, max 3 reserved); buy a card |
| Hand limit | 10 tokens at the end of a turn |
| Patron visits | automatic at the end of your turn, at most one per turn; you choose if several qualify |
| End | when someone reaches 15 points the round is finished; most points wins, ties go to fewer cards bought |

### Modules

| Module | In short |
|---|---|
| Cities | 3 cities replace the patrons; fulfilling one (prestige plus cards) ends the game after the round, and only fulfillers can win. |
| Trading Posts | 5 posts with lasting powers, opened with enough cards of certain colours, at most one per turn. |
| The Orient | a second row of 2 cards per tier: gold cards, colour copies, double bonuses, free cards and sacrifice cards. |
| Strongholds | after each purchase place, move or remove a stronghold; occupied cards are locked; three on one card allow a conquest. |

## Rules summary (duel)

| | |
|---|---|
| Win | at the end of your turn: 20 prestige, or 10 crowns, or 10 prestige on cards of one colour |
| Board | 25 places filled from the bag: 4 of each gem, 2 pearls, 3 gold (plus 4 glassware with the Counterfeiters) |
| Optional actions | use privileges (1 token each, not gold), then refill the board (your opponent takes a privilege) |
| Main action | take up to 3 adjacent tokens in a line; or take a gold and reserve (max 3); or buy a card (or a counterfeiter) |
| Royals | choose one at 3 and at 6 crowns |
| Hand limit | 10 tokens |

## Files

Settings and statistics live in the Java preferences store (the registry on Windows, a property
list on macOS, `~/.java` on Linux). The unfinished game is a small text file in:

| System | Folder |
|---|---|
| Windows | `%APPDATA%\Lapidary` |
| macOS | `~/Library/Application Support/Lapidary` |
| Linux | `$XDG_DATA_HOME/lapidary`, normally `~/.local/share/lapidary` |

Start Java with `-Dlapidary.home=<folder>` to keep it elsewhere, for example on a USB stick.

## Design

| Package | Responsibility |
|---|---|
| `core` | Immutable classic model and the rules engine with its four modules (`Rules.apply` returns a new `GameState`; `Purchases` works out what a purchase still needs to decide). |
| `duel` | The duel and the Counterfeiters: immutable `DuelState`, `DuelRules` applying one move at a time (a turn is several moves), and `DuelAi`, which plans by rolling out its turn. |
| `ai` | Classic computer players: a position evaluator plus greedy (Easy/Normal) or look-ahead (Hard) search. Computer players never look at hidden cards. |
| `session` | `Ruleset<S, M>` describes a game; `GameSession` and `LocalSession` (the authoritative game, offline and LAN host) work with any ruleset. `GameMode` names the game and its modules. `SavedGame` stores a game as its deal and moves, and `AutoSaver` keeps it current. |
| `net` | Line-based TCP protocol, host server, client mirror session and UDP discovery. |
| `audio` | Synthesized sound: instruments, sound effects, music composed while it plays (`MusicGenerator`), a mixer with volume glides, crossfades and a limiter (`MixBus`), and `AudioEngine`, which plays it all on its own thread through `javax.sound`. |
| `profile` | Settings, statistics and the saved game, stored where each platform expects. |
| `ui` | JavaFX screens (`GameView` for the classic game, `DuelView` for the duel) and procedurally drawn cards, gems, tokens, patrons, cities, posts and royals. The table is built once with fixed-size slots that are updated in place and scaled as a whole to the window (`GameLayout`), so nothing shifts while playing; `TurnEffects` (unit tested) works out which pieces moved in a turn and `Effects` flies them across an overlay layer. |

Network play is lockstep: the host sends the game mode and shuffle seed once and then every accepted move;
each machine replays the turns with the same rules engine, so states cannot drift. The host
validates every turn, and if a network player leaves mid-game a computer player takes over the seat.
