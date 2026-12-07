# Jukebox GUI MP3

A fork of [Jukebox GUI](https://github.com/armaninyow/Jukebox-GUI) 4.3.0 for
**Minecraft 26.3 / Fabric** that adds a custom MP3 disc flow powered by
[AudioPlayer](https://modrinth.com/mod/audioplayer).

- Shift-right-click a jukebox to open the GUI.
- Put a music disc in the jukebox slot.
- Click **MP3**, upload a track, refresh, select it, and **Apply — 10 levels**.
- Works without cheats or op. The 10 XP levels are checked and deducted on the
  server. Direct `/audioplayer apply` is blocked for players so it can’t bypass
  the cost.
- The same jar goes on the server and every client. Clients do **not** need
  AudioPlayer. AudioPlayer is server-side.

## Download and install

**Download page:** https://kaidamiani985-arch.github.io/jukebox-gui-mp3/

**GitHub releases:** https://github.com/kaidamiani985-arch/jukebox-gui-mp3/releases

Requirements:

- Minecraft **26.3**
- Fabric Loader **0.19.5+**
- Fabric API
- Java 25
- **AudioPlayer 2.5.2+26.3** on the server
- Simple Voice Chat on clients for audio playback
- This jar on the server **and every client**

Remove the original Jukebox GUI jar if you have it. Use only this fork.

## Build from source

The AudioPlayer jar is a compile-only dependency and is not redistributed here.
See `26.3/libs/README.md` for the exact file and link.

```bash
./gradlew :26.3:build
```

## Credits

- Original Jukebox GUI by **Armaninyow**, licensed CC0-1.0.
- AudioPlayer by **henkelmax** (server-side dependency, not bundled).
- Simple Voice Chat by **henkelmax**.
- This fork’s MP3 bridge and GUI changes are CC0-1.0.
