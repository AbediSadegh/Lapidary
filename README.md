# Lapidary

[![CI](https://github.com/AbediSadegh/Lapidary/actions/workflows/ci.yml/badge.svg)](https://github.com/AbediSadegh/Lapidary/actions/workflows/ci.yml)

A gem-trading, engine-building card game written in Java 27 with JavaFX. Play against computer
opponents, hot-seat on one screen, over your local network, or online through a Lapidary server
(Spring Boot 4.2). Claude can join in: as your coach against the computer, as the analyst for
friends sharing a screen, and as the live commentator of online games.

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

JavaFX, Spring Boot and Jackson are fetched from Maven Central by the build; JavaFX for your
operating system. Library versions live in `gradle/libs.versions.toml`. Music and sound use
the Java sound API, so they work on every platform with no extra libraries; on a machine without a
sound device the game simply stays silent.

## Project layout

| Module | What it is |
|---|---|
| `engine` | The game without a user interface: rules, computer players, sessions, the network protocol, and the client for online servers. Depends only on Jackson. |
| `assistant` | Claude as coach, analyst and commentator, on the official Anthropic Java SDK. Used by the desktop game and the server. |
| `app` | The JavaFX desktop game. |
| `server` | The Spring Boot online server. |

## Run

```bash
./gradlew run
```

Or build a standalone distribution with start scripts for Unix and Windows in
`app/build/install/lapidary/bin`:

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

That makes `app/build/jpackage/Lapidary`, a ready-to-run folder. For an installer, add
`-PinstallerType=` with `msi` or `exe` on Windows (needs the WiX toolset), `dmg` or `pkg` on
macOS, and `deb` or `rpm` on Linux.

The icon is drawn in code (`AppIcon`); `./gradlew icons` regenerates `app/src/packaging/lapidary.png`,
`.ico` and `.icns` after a change.

## Online server

The server hosts games for players anywhere. It runs the same rules engine as the game: it checks
every move, plays the computer seats and relays each move to the players.

```bash
./gradlew :server:bootRun
```

Or build one runnable jar and start it on any machine with Java 27:

```bash
./gradlew :server:bootJar
```

```bash
java -jar server/build/libs/lapidary-server.jar
```

Or run it in a container: each release publishes an image for x64 and ARM64 servers.

```bash
docker run -p 8080:8080 ghcr.io/abedisadegh/lapidary-server:latest
```

`docker build -t lapidary-server .` builds the image from this repository.

It listens on port 8080; players connect with *Play online* in the game and the server's address,
such as `games.example.com` (port 8080 is assumed) or `https://games.example.com` behind an HTTPS
proxy. Behind a proxy, also set `server.forward-headers-strategy=native` so the per-client game
limit counts players' addresses rather than the proxy's. Opening the address in a browser shows the server's status and open games.

Settings go in `server/src/main/resources/application.properties`, on the command line
(`--lapidary.max-games=50`) or in environment variables (`LAPIDARY_MAX_GAMES=50`):

| Setting | Default | Meaning |
|---|---|---|
| `server.port` | 8080 | Port to listen on |
| `lapidary.name` | Lapidary server | Name shown to players |
| `lapidary.max-games` | 200 | Games held at once; creating more is refused until some end |
| `lapidary.max-games-per-client` | 10 | Games one address may have open at once, so no one client can fill the server |
| `lapidary.computer-delay` | 700ms | Pause before a computer player moves |
| `lapidary.computer-threads` | 0 | Threads for computer players; 0 means one per processor |
| `lapidary.join-timeout` | 2m | A new game nobody joins is removed after this |
| `lapidary.idle-timeout` | 30m | A game, or a lobby still waiting for players, with no move or message for this long is ended |
| `lapidary.finished-timeout` | 10m | A finished game stays open this long |
| `lapidary.ping-interval` | 30s | Connections are checked this often (keeps proxies from closing them) |

The HTTP API, used by the game and open to other tools (errors are RFC 9457 problem details):

| Request | Answer |
|---|---|
| `GET /api/info` | The server's name, version, protocol, games and players |
| `GET /api/games` | Public games, those waiting for players first |
| `GET /api/games/{code}` | One game, listed or not |
| `POST /api/games` | Creates a game, for example `{"host":"Ada","mode":"CLASSIC:CITIES","seats":[{"computer":false},{"computer":true,"difficulty":"HARD"}],"listed":true}` |
| `GET /actuator/health` | Health check for load balancers and container platforms |

Games are played over a WebSocket at `/play/{code}`, one protocol line per text message: the same
protocol as LAN games, plus rejoining: each person gets a secret token on joining, and a
connection that opens with `REJOIN` and that token takes the seat back and receives the game so
far. Lines of live commentary arrive as `COMMENT`.

### Live commentary

The server can give its online games a commentator, written by Claude: a line when the game starts,
when a round begins or someone scores big, and when it ends, in every player's log. It is offered
when the server has a Claude API key, and each game asks for it when it is created (*Live
commentary* in the game's *Create a game* dialog, or `"commentary": true` in `POST /api/games`).
The commentator sees only what every player sees. Each line is a request to the API, billed to the
server's key: `max-lines` bounds what one game costs, and Claude Haiku 5.5 costs far less than the
default Claude Opus 5.5.

| Setting | Default | Meaning |
|---|---|---|
| `lapidary.commentary.api-key` | empty | The Claude API key (`LAPIDARY_COMMENTARY_API_KEY`); empty to use `ANTHROPIC_API_KEY` |
| `lapidary.commentary.model` | claude-opus-5-5 | `claude-opus-5-5`, `claude-sonnet-5-5` or `claude-haiku-5-5` |
| `lapidary.commentary.max-lines` | 40 | Lines in one game at most; the last is kept for its end |
| `lapidary.commentary.min-interval` | 8s | Least time between two lines |
| `lapidary.commentary.enabled` | true | Turns commentary off even when a key is set |

## Test

```bash
./gradlew test
```

`./gradlew check` (part of `build`) also measures test coverage with JaCoCo and fails if a module's
tests cover fewer lines or branches than its floor in `build.gradle.kts`. The floors sit a little
below today's coverage; raise them as tests are added. To see the figures:

```bash
./gradlew coverageSummary
```

The full report for each module, line by line, is in `<module>/build/reports/jacoco/test/html`.
CI adds the summary to every run and keeps the reports as the `coverage-report` artifact.

## Continuous integration and releases

GitHub Actions builds and tests every pull request and every commit to `main` on Linux, Windows
and macOS, checks test coverage, and checks that the server image builds and answers
(`.github/workflows/ci.yml`).
Dependabot proposes library, action and base image updates weekly.

To release, set the new version in `build.gradle.kts`, merge it, then tag that commit:

```bash
git tag v1.3.0
```

```bash
git push origin v1.3.0
```

The tag must match the version. `.github/workflows/release.yml` then tests everything again and
publishes a GitHub release with the game for Windows (MSI installer and zip), macOS on Apple
silicon (DMG and zip) and Linux on x64 and ARM64 (DEB and tar.gz), each with its own Java runtime,
plus the server jar and checksums; and it pushes the server image to the GitHub Container Registry.
A pull request that changes how releases are built runs the same jobs without publishing.

## Playing

- **Play on this computer**: choose Classic (tick any modules) or Duel (optionally with the
  Counterfeiters), then the seats: each a human or a computer player (Easy, Normal, Hard).
  Several humans share the screen; a curtain hides the next player's reserved cards between turns.
- **Host a LAN game**: choose the game and the seats (network players or computer players), share
  the address shown, and press *Start* once everyone has joined. Joining players see the game chosen. Uses TCP port 47810 (another free port if it
  is taken) and UDP port 47811 for discovery; allow them through your firewall.
- **Join a LAN game**: *Search the network* lists hosted games, or type the host's address.
- **Play online**: enter a server's address to see its public games. Join one, join a friend's
  private game with its six-letter code, or create one: choose the game, and for each seat a person
  online or a computer player, and whether it is listed publicly. A game starts as soon as every
  seat for a person is taken. If someone's connection drops mid-game, a computer player plays their
  seat while the others play on (if no one else is connected, the game waits for them instead).
  The game offers to **Rejoin**, which takes the seat back and carries on from the current position;
  after a crash or restart, *Play online* offers *Rejoin your game* once you connect to that server.
- **Claude**: in a game on this computer, a tab beside the log holds Claude. Playing the computer
  alone, it is your **coach**: *What should I do?* recommends a move, grounded in the best turns
  the strongest computer player finds, and explains why; *Explain the last turn* and *Teach me*
  explain what happened and the rules and strategy behind it; ask it anything about the game, and
  turn on a short tip after each of your turns if you like. With friends sharing the screen it is
  the **analyst**: who is ahead and why, a review of the last round, and a report when the game
  ends, for everyone at once. It sees only what you could see: never anyone's face-down cards, nor
  the decks. Set it up in Settings, *Set up the assistant*: sign in with `ant auth login` (the
  Anthropic CLI) or paste an API key from console.anthropic.com. Questions are sent to Anthropic
  and billed to that account; nothing is sent until you ask. Claude Opus 5.5 answers by default;
  Claude Sonnet 5.5 and Claude Haiku 5.5 are quicker and cost less.
- **Resume your game**: games on this computer are saved after every move. Leave one, or close
  the program, and the menu offers to resume it exactly where it was. Starting a new game asks
  before replacing it; finished games are removed.
- **Settings**: master, music and effect volumes, mute, full screen, animation speed (full, fast
  or off), the table's felt colour, how quickly computer players move, whether affordable cards
  are outlined, and whether to hear about new versions. Changes apply at once and are remembered.
- **New versions**: once a day the game asks GitHub whether a newer release is out and, if so, says
  so at the top of the start screen, with a button that opens the download page. Nothing is sent
  but the request itself. *Skip this version* hides that release; turn the check off in Settings.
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
| `net` | The line-based protocol over TCP (LAN) or WebSocket (online), the LAN host, the client mirror session and UDP discovery. |
| `online` | The online server's API types, server addresses, and `OnlineClient`, which finds, creates and joins games. |
| `audio` | Synthesized sound: instruments, sound effects, music composed while it plays (`MusicGenerator`), a mixer with volume glides, crossfades and a limiter (`MixBus`), and `AudioEngine`, which plays it all on its own thread through `javax.sound`. |
| `profile` | Settings, statistics and the saved game, stored where each platform expects. |
| `assistant` | `Claude` reaches the Messages API through the official SDK (cached instructions, effort per role, refusal fallbacks, streaming); `Briefing` writes a game out as text for one seat or for everyone, hiding face-down cards; `Coach`, `Analyst` and `Commentator` are the three roles; the coach's suggestions come from the Hard computer player's ranked turns (`AiPlayer.rankTurns`). `RuleBook` (in `session`) gives the assistant the same rules the players read. |
| `server` | `GameRegistry` holds every game; each `GameRoom` runs one, from its lobby to its end; `GameController` is the HTTP API and `PlayHandler` the WebSocket endpoint. A `CommentaryDesk` per game writes its commentary on virtual threads, paced and capped. |
| `ui` | JavaFX screens (`GameView` for the classic game, `DuelView` for the duel) and procedurally drawn cards, gems, tokens, patrons, cities, posts and royals. The table is built once with fixed-size slots that are updated in place and scaled as a whole to the window (`GameLayout`), so nothing shifts while playing; `TurnEffects` (unit tested) works out which pieces moved in a turn and `Effects` flies them across an overlay layer. |

Network play, on the LAN and online, is lockstep: the host sends the game mode and shuffle seed once and then every accepted move;
each machine replays the turns with the same rules engine, so states cannot drift. The host
validates every turn, and if a network player leaves mid-game a computer player takes over the seat.
On an online server the player can come back: the server replays the moves so far to them and the
computer hands the seat back.
