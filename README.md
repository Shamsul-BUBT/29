# Twenty-Nine

Android app for the international 29 card game with:

- Core game logic and rule enforcement
- Bot opponents for solo play
- Multiplayer room support through a Kotlin WebSocket server

## Project layout

- `game-core` contains the shared 29 engine, bot heuristics, and network messages
- `app` contains the Android Jetpack Compose client
- `server` contains the multiplayer backend

## Current status

The repository is scaffolded in source form. The local environment does not currently have Flutter, Dart, Node, npm, or Gradle installed, so I could not run a build here.

## Next steps

1. Open the project in Android Studio or another Kotlin/Gradle-capable environment.
2. Sync Gradle so the missing wrapper and Android SDK pieces can be resolved by the IDE.
3. Run the Android client with either local bots or a multiplayer room.
