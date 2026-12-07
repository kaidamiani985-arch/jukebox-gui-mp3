# Jukebox GUI MP3

A fork of [Jukebox GUI](https://github.com/armaninyow/Jukebox-GUI) 4.3.0 for
**Minecraft 26.3 / Fabric** that turns the jukebox into a simple custom-disc
bench, powered by [AudioPlayer](https://modrinth.com/mod/audioplayer).

## How it works

Shift-right-click a jukebox and you get one plain, vanilla-looking screen:

- **Left slot** — put the music disc you want to overwrite.
- **Right slot** — take the finished disc.
- **Name field** — pre-filled with the disc's current name. Edit it to rename.
- **Upload MP3** — opens the upload page in your browser. Once the upload
  finishes, the disc appears in the right slot automatically. While it waits,
  the same button becomes **Cancel upload**. The page has one **Upload**
  button: MP3/WAV files upload directly, other audio is converted first.
- **Rename — 1 level** — rename a disc that already has custom audio.
- **Revert — Free** — restore the original vanilla disc.

There is no song list, no browser, no preview, and no playback in this screen.
You upload your own file, it goes straight onto the disc, and you take the
physical disc out. If you uploaded the wrong file, upload another one. If your connection drops
while a disc is in the screen, it is dropped at your feet instead of being lost.

## Cost

- Uploading is free.
- Applying custom audio costs **10 XP levels**.
- Applying audio and renaming in the same step costs **11 XP levels**.
- Renaming a custom disc later costs **1 XP level**.
- Reverting to the original disc is **free**.
- Failed applies do not charge.
- No cheats, op, `/xp`, or command permissions are needed. The server checks
  and deducts the levels itself.
- Direct `/audioplayer apply` is blocked for players so it cannot bypass the
  cost. Console/RCON can still apply audio for admin recovery.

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

The same jar goes on the server and in every client's `mods` folder. Clients do
not need AudioPlayer; it stays server-side.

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
- This fork's custom-disc bridge and GUI changes are CC0-1.0.
