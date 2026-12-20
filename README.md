# NickPlugin

Packet-based nicknames for **PaperMC** (PacketEvents). The name tag above the head, the tab list and the chat show
the nick, without relogging, including on Lunar Client, Badlion and similar clients.

- Java 21, Maven
- **Requires the [PacketEvents](https://modrinth.com/plugin/packetevents) plugin** in your `plugins/` folder (compiled against 2.15.1)
- Compiled against the Paper API 1.20.4, runs on Paper 1.20.4 up to 1.21.x
- Not made for Folia

## Commands

| Command | Effect | Permission |
|---|---|---|
| `/nick <name>` | your own nickname | `nick.use` |
| `/nick <player> <name>` | nickname for a player | `nick.other` |
| `/nick random [player]` | random, guaranteed unused name | `nick.random` (+ `nick.other` for others) |
| `/nick reset [player]` / `/unnick [player]` | restore the real name (and skin) | `nick.use` (+ `nick.other` for others) |
| `/nick list` | all active nicks with the real name | `nick.list` |
| - | choose names that were already used on the server | `nick.bypass.blacklist` |

`nick.*` contains all permissions. By default only operators have access; give the permissions with LuckPerms or similar.

`random`, `reset` and `list` are subcommands. To nick yourself with one of those words use `/nick <your-name> random`.

**Name rules:** 3-16 characters, only `a-z A-Z 0-9 _`. The name must not be blacklisted and must not be used by another
nicked player (the latter also applies with the bypass permission).

## Blacklist and random names

- The blacklist contains all names from `Bukkit.getOfflinePlayers()`, `usercache.json`, every player who joins and the
  file `plugins/NickPlugin/used_names.json`. Lookups are case-insensitive and O(1) through a HashSet.
- `/nick random` combines words, prefixes, syllables, tags (`YT`, `HD`, `PvP`, ...), numbers (`99`, `2008`, ...),
  leetspeak and letter-case patterns. There is no fixed name list. The generator loops until a free name is found.

## Building with GitHub Actions

1. Create a repository and upload the contents of this folder so that `pom.xml` and the `.github` folder are in the root.
   If `.github` is missing after an upload in the browser, create `.github/workflows/build.yml` with
   **Add file -> Create new file** and paste the content.
2. The build starts on every push, or manually via **Actions -> Build NickPlugin -> Run workflow**.
3. Download: **Actions** -> latest run -> **Artifacts** at the bottom -> **NickPlugin**. Unzip it to get `NickPlugin-1.0.1.jar`.
4. Put the JAR and the PacketEvents plugin into `plugins/` and restart the server (no `/reload`).

## Configuration (`plugins/NickPlugin/config.yml`)

- `persist-nicks`: nicks survive restarts and relogs (file `nicks.yml`). With `false` the nick is removed on quit.
- `hide-real-skin`: `true` = nicked players use the default skin, `false` = the real skin stays visible.
- `refresh-delay-ticks`: how long observers briefly lose sight of the player while the profile is re-sent.
- `debug`: prints which packets are rewritten and who is refreshed.
- `messages.*`: all texts in MiniMessage format.

If you update from an older version, delete the old `plugins/NickPlugin/config.yml` once so the English messages are generated.

## How it works

1. The server never changes the real profile of a player. `player.getName()` stays the real name.
2. `NickPacketListener` replaces the `UserProfile` in every outgoing `PlayerInfoUpdate` (action `ADD_PLAYER`) with one that carries the nick.
   The client derives the name tag and the tab entry from this profile.
3. When a nick is set or removed, the player is briefly re-sent to everyone who can see them (`hidePlayer` -> `showPlayer`).
   The same happens after respawn and world change. Players hidden by a vanish plugin are not touched.
4. `displayName` and `playerListName` are set through the Adventure API, chat uses the nick through the `AsyncChatEvent` renderer.

## Troubleshooting: the name tag does not change

- You never see your own name tag. Test with a second account (or a friend) looking at you.
- Set `debug: true` in the config and restart. In the console you should see
  `Hooked into PacketEvents ...`, `Packet interception works ...` and, after `/nick`, lines like
  `[debug] Refreshing ... for 1 observer(s)` and `[debug] Rewrote profile Steve -> NewName for Alex`.

## Known limits

- Texts from other plugins or the server that print the real name (join/quit/death messages, `/msg` tab completion,
  scoreboards, team prefixes) are not changed.
- Plugins that set name tags through scoreboard teams can interfere with the nick.
- A brand new player whose real name happens to equal an assigned nick cannot be prevented.
