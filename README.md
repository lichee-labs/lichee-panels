<p align="center"><img src="docs/banner.svg" alt="Lichee Panels" width="100%"></p>

<p align="center">
  <a href="../../releases/latest"><b>Download the APK</b></a> ·
  <a href="#features">Features</a> ·
  <a href="#install">Install</a> ·
  <a href="#license">License</a>
</p>

**Miss Samsung Edge Panels on your Pixel?** Swipe in a tiny lychee and your favorite apps are already waiting.

Lichee Panels puts a small lychee on the edge of your Android screen. Swipe it in from any app and your favorite apps are right there. It learns which ones you use most, so there's no list to build first.

<p align="center"><img src="docs/panel.svg" alt="The panel: nine learned apps in a three by three grid, My apps, and the lesser drawer" width="290"><br><sub>Illustration with sample apps. Yours fills with the apps you use.</sub></p>

## Free means free

- **No paywall.** There is no Pro version, and new features won't become one.
- **No ads, accounts or tracking.** The app doesn't have internet permission, so it can't send your data anywhere.
- **Open source, and it stays that way.** Anyone who distributes a modified version has to share its source under the same license.

## 100% vibe coded

Lichee Panels started as an idea and a wish list. The idea, taste and "no, make it three wide" came from a human. The Kotlin came from AI, through [Claude Code](https://claude.com/claude-code). The first build and the 3×3 grid you see above landed on a real phone the same afternoon.

The result is under 120 KB, with no third-party app libraries. Got an idea for it? [Open an issue](../../issues/new/choose). You don't need to know how to code to help shape it.

## Features

- **Smart row:** nine icons that learn your most used apps, or switch to your most recent ones
- **Stays put:** at most one icon changes per day, so your muscle memory survives. Pin the ones that should never move.
- **My apps:** your own grid, filled from an A–Z picker
- **Lesser drawer:** long-press an app to tuck it out of the way without uninstalling it
- **Never suggest:** keep an app out of the smart row for good
- **Movable handle:** hold and drag to move it, or hold and let go to hide it until the screen next turns on
- **Finger-following swipe**, with animations that switch off in battery saver
- **Light when idle:** one service and one small handle. No polling, timers, alarms or wakelocks.

## Install

You need Android 10 or newer.

1. Download the APK from the [latest release](../../releases/latest) and open it. Android will ask you to allow installs from your browser or file manager.
2. Open Lichee Panels and grant **Display over other apps**. The handle appears.
3. Grant **Usage access** so it can learn your apps. This is optional; without it, Lichee learns only from apps you open in the panel.

**Grant button greyed out?** Open App info, tap the menu at the top right, then **Allow restricted settings**.

**Want a cleaner notification drawer?** Long-press "Lichee Panels is on" and "Lichee Panels is displaying over other apps" and turn each one off.

### Permissions

| Permission | Why | Required |
|---|---|---|
| Display over other apps | Shows the handle and panel | Yes |
| Usage access | Learns your most used and recent apps, on the phone only | No |
| Notifications | Android ties one to the background service; you can leave it off | No |
| Foreground service | Keeps the handle on screen | Automatic |
| Run at startup | Brings the handle back after a reboot | Automatic |

## Tested on

One phone so far: a **Google Pixel 11 Pro XL** on Android 17 (API 37), with gesture navigation and Niagara Launcher. Other phones running Android 10 or newer should work but haven't been tried. If you try one, please [share how it went](../../issues/new/choose).

| Checked on the phone | Not checked on the phone yet |
|---|---|
| Opening over other apps by swipe and tap | Hiding the handle, Never suggest, the short smart row |
| Closing by Back, tapping outside and swiping | Vibration and battery saver behavior |
| Learned apps, Recent, pin, demote, restore | Using the panel without usage access |
| Launching apps and the app picker list | Closing on rotation, screen off or Home |
| Data surviving force-stop, reboot and updates | Phones from other makers, foldables and tablets |

The learning rules also have 12 automated tests. Most of the phone checks were done on an earlier build the same day.

In a 30-second idle check on the first build, it used about 0.07% of one CPU core and 55 MB of memory. Lowering that memory figure is next on the list.

## How it learns

An app counts as opened when it's on screen for at least 3 seconds, and more than 30 seconds have passed since you last left it. Each open adds a point, and points halve every 7 days. A new app takes over the weakest unpinned spot only when it scores over 1.2 times as much, and at most once a day.

## Build it yourself

You need JDK 17 and the Android SDK (platform 36).

```
./gradlew testDebugUnitTest assembleDebug
```

Release builds are signed with a private key that isn't in this repository. Yours will be unsigned unless you add your own key.

## Inspiration

Lichee Panels was inspired by **Fossor Panels** and **Samsung Edge Panels**. It's an independent project, written from scratch and not affiliated with or endorsed by either.

## License

[GNU GPL v3](LICENSE), with an attribution term in [NOTICE](NOTICE). In short:

- Use it, study it, change it and share it for free.
- If you share a modified version, share its source under the same license.
- Keep the credit: **Original idea by [lichee-labs](https://github.com/lichee-labs)**.

The license text is what counts; this list is only a summary.
