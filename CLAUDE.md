# HardcoreResetCycle

A Paper plugin. README.md describes the behavior; README_ja.md is its Japanese translation, so change both together.

## Verification

Run both before every commit. They need Java 25, and the second also Python 3.9+ and network access. The script runs on macOS and Linux.

```bash
./gradlew build
EULA=true scripts/smoke_test.py
```

- `./gradlew build` compiles with warnings as errors and runs the unit tests. CI runs only this. Success: `BUILD SUCCESSFUL`.
- `scripts/smoke_test.py` runs the built jar on real servers, every supported Paper version at the same time, each with up to 1 GB of heap. It ends a run from the console and checks the archive, the new world, `carry-over` and an ordinary restart. Success: `PASS` for every version and exit code 0. It takes about a minute, longer when it has to download Paper. `EULA=true` states that you agree to the [Minecraft EULA](https://aka.ms/MinecraftEULA).
- When it fails, it prints the reason and the directory of that server below `build/smoke/runs/`, which has one log per start. To try one version: `EULA=true scripts/smoke_test.py 26.3`.
- The supported versions are in `VERSIONS` in the script and in both READMEs. Change them together.

### With a real player

No player joins in the smoke test. After a change to deaths, rules, spectating, the countdown display or the login check, also check it with a Minecraft client:

1. Create a directory below `build/`, put a Paper jar in it, the built plugin in `plugins/`, and `hardcore=true` and `server-ip=127.0.0.1` in `server.properties`.
2. Start the server there with `java -Dcom.mojang.eula.agree=true -jar <paper jar> --nogui`, join `127.0.0.1` and run `kill <player>` in the server console.
3. With the default rule, success is: the death and the countdown are announced, the player is disconnected with the reason, and the server stops. After a change to the login check, set `countdown-seconds: 60` in `plugins/HardcoreResetCycle/config.yml` first and try to join with a second account during the countdown: it is refused with the `refused` message of `lang/en.yml`.
4. Start the server again. Success is: the log has `run 2 starts`, and the player joins a new world alive.
5. For `all-dead` and spectating, set `rule: all-dead` in `config.yml`, restart and repeat with two accounts: the first to die watches the other, and the reset comes only after the second death.

If this cannot be done, say so in the pull request.

## Releases

A push to `main` publishes a release when `version` in `gradle.properties` has no tag yet. Change `version` only to release.
