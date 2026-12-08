# Jukebox GUI MP3

A fork of [Jukebox GUI](https://github.com/armaninyow/Jukebox-GUI) for
**Minecraft 26.3 / Fabric** that turns music discs into editable, multi-song
playlists, powered by [AudioPlayer](https://modrinth.com/mod/audioplayer).

**Release:** `4.4.0-playlist1`

## Screens

### Create / edit screen

Shift-right-click an **empty** jukebox.

- **Input slot** — put the music disc you want to work on.
- **Output slot** — take the finished disc.
- **Disc name** — centered name field.
- **Upload MP3 — 2/song** — opens the browser upload page with a fresh link.
  The page accepts **one or many** MP3/WAV files. Up to **32 songs** can be on
  one disc, **64 MB per file**, and **5 minutes per file**.
- **Rename — 1 level** — rename a custom disc.
- **Revert — Free** — restore the original vanilla disc.
- If the connection drops while a disc is in the screen, the disc is returned
  to you instead of being lost.

### Playing / playlist screen

Shift-right-click a jukebox that already contains a disc.

- Play / pause
- Previous / next song
- Shuffle
- Loop
- Scrollable song list with the current song highlighted
- No editing buttons — eject the disc and use the create/edit screen to change
  it

**Pause** stops the AudioPlayer channel. Pressing play again restarts the
current song from the beginning; AudioPlayer does not expose a seek position.

## Playlists and playback

- A disc stores individual audio IDs in its `jukeboxgui` custom data.
- Each song is a real AudioPlayer file, not one mixed MP3.
- Playback advances automatically at the end of each song.
- Shuffle creates a new random order each time playback starts.
- Loop wraps back to the first song (and reshuffles each cycle when shuffle is
  on).
- Old single-song AudioPlayer discs are converted to a one-song playlist when
  their playing screen is opened.
- Taking the disc, ejecting it, clearing it, breaking the jukebox, or stopping
  playback stops the actual AudioPlayer channel.

## Cost

- Uploading/applying a song: **2 XP levels per song**.
- Renaming a custom disc: **1 XP level**.
- Reverting to the original vanilla disc: **free**.
- Failed or cancelled uploads do not charge.
- The server checks and deducts levels itself; no op/commands needed.

## Version compatibility

The server checks a protocol handshake shortly after login.

- Current clients are silent.
- Older Jukebox GUI clients get a clickable chat notice with the latest
  release link.
- The notice repeats every **5 minutes** while an outdated client stays
  connected.
- Clients without the mod are disconnected with clickable download and dependency links.
- Old clients can still join, hear AudioPlayer discs, and use their old create
  screen. New playlist packets are not sent to clients that cannot use them.

When a future release changes `PROTOCOL_VERSION`, clients from earlier releases
are automatically detected as outdated.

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
- This fork's playlist, GUI, upload-page and playback changes are CC0-1.0.
