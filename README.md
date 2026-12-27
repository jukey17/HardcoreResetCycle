# HardcoreResetCycle

English | [日本語](README_ja.md)

[![Build and tests](https://img.shields.io/github/actions/workflow/status/jukey17/HardcoreResetCycle/release.yml?branch=main&label=build%20%26%20tests)](https://github.com/jukey17/HardcoreResetCycle/actions/workflows/release.yml?query=branch%3Amain)
[![Release](https://img.shields.io/github/v/release/jukey17/HardcoreResetCycle?label=release)](https://github.com/jukey17/HardcoreResetCycle/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/jukey17/HardcoreResetCycle/total)](https://github.com/jukey17/HardcoreResetCycle/releases)
[![Paper 26.1.2+](https://img.shields.io/badge/Paper-26.1.2%2B-blue)](https://papermc.io/downloads/paper)
[![Java 25](https://img.shields.io/badge/Java-25-orange)](https://adoptium.net/temurin/releases/?version=25)
[![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE)

A [Paper](https://papermc.io/) plugin that lets a hardcore server start over in a new world after every death.

1. When a participant dies, the plugin announces who died and how, counts down, disconnects everyone and stops the server.
2. On the next start, before the server opens the world, the finished world is moved to `hardcore-archives/`.
3. The next run begins in a new world.

While the run ends only once everyone has died, dead players can spectate the survivors.

## Requirements

- Paper 26.1.2 or later and Java 25. Spigot and Folia are not supported.
  Tested on Paper 26.1.2, 26.3 and 26.4.1.
- Something that starts the server again after it stops (step 3 below).

## Installation

This plugin replaces the world. If you already have a world you care about, back it up first.

1. Download `HardcoreResetCycle-<version>.jar` from [Releases](https://github.com/jukey17/HardcoreResetCycle/releases/latest) and put it in the server's `plugins/` directory.
2. Set `hardcore=true` in `server.properties`. Leave `level-seed` empty for a different world every time, or set it to get the same seed every time.
3. Make sure the server starts again after it stops. Use `restart: always` in Docker, `Restart=always` in systemd, your host's automatic restart, or a start script like this one:

   ```bash
   #!/usr/bin/env bash
   while true; do
     java -Xmx4G -jar paper.jar --nogui
     echo "Restarting in 10 seconds. Press Ctrl+C to cancel."
     sleep 10
   done
   ```

4. Start the server. The plugin is working when the log shows `run 1 starts`. The world that exists at this point becomes the first run.
5. Messages are in English by default. For Japanese, set `language` to `ja` in `plugins/HardcoreResetCycle/config.yml` and restart.

## Configuration

The settings are in `plugins/HardcoreResetCycle/config.yml` and are read when the server starts. If a value is invalid, the plugin logs an error and nobody can join until it is fixed.

| Setting | Default | Description |
| --- | --- | --- |
| `language` | `en` | The message file in `lang/`. `en` and `ja` are included and can be edited |
| `rule` | `first-death-until-end` | `first-death`: reset when one participant dies. `all-dead`: reset when every participant has died. `first-death-until-end`: one death until anyone enters the End, everyone from then on |
| `countdown-seconds` | `10` | Seconds until the reset (0 to 300) |
| `after-reset` | `stop` | `stop`: stop the server. `restart`: use the restart script configured in Paper. Do not combine `restart` with the automatic restart from step 3, or two servers will run. `external`: another plugin resets the world, see [For plugin developers](#for-plugin-developers) |
| `archive.directory` | `hardcore-archives` | Where finished worlds go. Must be on the same disk as the world |
| `archive.keep` | `-1` | How many finished worlds to keep. `-1` keeps all of them. With 0 or more, older worlds beyond that number are **deleted** |
| `carry-over` | `datapacks` | What to copy to the new world, as paths relative to the world directory |
| `new-world-commands` | none | Commands to run once at the start of each new run, for example to set game rules |

By default, finished worlds keep accumulating, so watch your free disk space.

## Commands and permissions

| Command | Permission | Default | Description |
| --- | --- | --- | --- |
| `/hardcore` | `hardcoreresetcycle.status` | Everyone | Shows the state of the run |
| `/hardcore reset confirm` | `hardcoreresetcycle.reset` | OP | Ends the run and resets, even if nobody has died |
| | `hardcoreresetcycle.exempt` | Nobody | Players with this permission count neither as participants nor as deaths. Meant for staff. OPs do not have it unless you grant it |

## Good to know

- Everyone who has joined at least once during a run is a participant, even while offline. When everyone has to die, a player who never comes back prevents the reset. Use `/hardcore reset confirm` in that case.
- Inventories, advancements, statistics, scoreboards and game rules start fresh with the world. The whitelist, OPs and bans are kept.
- Since Paper 26.1, worlds created by other plugins are also inside the world directory and are archived with it. List the ones to keep in `carry-over`. A warning is logged at startup about any that are not listed.
- Data that other plugins store in `plugins/`, such as balances and land claims, is not deleted.
- Settings in `dimensions/minecraft/<name>/paper-world.yml` are not carried over. Put them in `config/paper-world-defaults.yml`.
- Only worlds that have this plugin's record and match the finished run are moved or deleted. If the world is a symbolic link or the archive directory is on another disk, the plugin moves nothing, logs an error and lets nobody join.
- If you restore a finished world from the archive and start it, nobody can join. To continue playing it, stop the server, delete `hardcore_reset_cycle/` inside the world, and start again.

## For plugin developers

Other plugins can follow a run, delay a reset, and replace the world in their own way. None of this is needed for normal use. The API is the package `io.github.jukey17.hardcoreresetcycle.api` in the jar.

Compile against the jar and declare the dependency in `paper-plugin.yml`:

```yaml
dependencies:
  server:
    HardcoreResetCycle:
      load: BEFORE
      required: true
      join-classpath: true
```

`HardcoreReset` is registered in the `ServicesManager`. It returns the current run, ends the run with your own reason, and sets the text of `<label>` in the messages.

| Event | When | What you can do |
| --- | --- | --- |
| `RunChangeEvent` | Every time the run has changed and was saved | Read the participants, the deaths and the state |
| `ParticipantDeathEvent` | During the first death of a participant | |
| `SpectateStartEvent` | Before a dead player is moved to a survivor | Delay it with `waitFor` |
| `RunEndEvent` | After the countdown, before everyone is disconnected | Delay it with `waitFor` |
| `WorldResetEvent` | Only with `after-reset: external`, after everyone was disconnected | Take over the reset with `accept` |

`waitFor` takes a `CompletionStage`. The plugin waits for at most 30 seconds.

With `after-reset: external` this plugin neither moves the world nor stops the server, and it does not use `archive` and `carry-over`. Your side has to stop the server, replace the world and start the server again. Nobody can join until then. For example, this leaves a request for a script:

```java
@EventHandler
void onReset(WorldResetEvent event) {
	try {
		Files.writeString(Path.of("reset-request"), event.getRun().number() + "\n");
		event.accept();
	} catch (IOException e) {
		getLogger().log(Level.SEVERE, "cannot write the request", e);
	}
}
```

While no plugin accepts the event, an error is logged and the event is called again every 10 seconds.

## Building

With Java 25, run the following. The jar is written to `build/libs/`.

```bash
./gradlew build
```

## Releasing

Set `version` in `gradle.properties` to the new version and merge it into `main`.

GitHub Actions then runs the tests and the build, creates a tag such as `v0.1.0`, and publishes a release with the jar and its SHA-256. Nothing is published if the version already has a tag or the tests fail. A version with a hyphen, such as `0.2.0-beta.1`, becomes a pre-release.

## License

[MIT License](LICENSE)
