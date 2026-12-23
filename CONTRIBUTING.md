# Contributing

Ideas, bug reports and code are all welcome. AI-assisted code is fine; the whole app was made that way. Please try your change before you send it.

## What fits

Lichee Panels is a simple app drawer that costs almost nothing while idle. These rules keep it that way:

- No internet permission, ads, trackers, accounts or paid features
- No polling, timers, alarms or wakelocks while idle
- No accessibility service
- Kotlin and Android Views only, with no third-party app libraries

## Sending a change

1. Open an issue first for anything large.
2. Run `./gradlew testDebugUnitTest assembleDebug`.
3. Say which phone and Android version you tried it on.

Contributions are accepted under the project's license: GPL v3 with the attribution term in [NOTICE](NOTICE).
