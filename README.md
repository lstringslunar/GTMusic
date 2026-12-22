# GTMusic

**GTMusic** is a GTNH add-on that introduces an in-game GT-styled music player machine.

Play your own music, build playlists, and share a synchronized soundtrack across your Minecraft world.
The server coordinates playback, while audio files are stored and played locally on each client.
Players will only hear tracks they have installed locally. No files or audio data are transferred during playback.

Single Blocks:  
<img width="512" alt="Single Blocks" src="https://github.com/user-attachments/assets/89264dd5-b009-4c6d-a073-2082e7b64cbe" />  
GUI:  
<img width="512" alt="image" src="https://github.com/user-attachments/assets/d6697489-3eec-4a53-a5e4-0656166c3822" />  


## Features

- **Multiple Audio Formats:** Supports FLAC, MP3 and OGG Vorbis.
- **Custom Playlists:** Add and remove tracks using the machine GUI.
- **Playback Controls:** Play, pause, and shuffle tracks.
- **Spatial Audio:** Toggle 3D sound and configure playback distance.
- **Multiple Tiers:** Available from LV to IV.

## Required Dependencies:

- GT5-Unofficial (GTNH)
- ModularUI 2 (≥2.4.6)

## Supported Audio Codecs

| Codec  | Extension | Implementation | License | Bundled   |
|--------|-----------|----------------|---------|------------|
| FLAC  | `.flac` | jFLAC | LGPL 2.1 | ✓   |
| MP3  | `.mp3` | JLayer | LGPL 2.1 | ✓ |
| Ogg Vorbis  | `.ogg` | JOrbis | LGPL 2.1 | ✗  |

## Music Folder

Place your music files inside your Minecraft directory:

```text
.minecraft/
└── music/                        # Created automatically
    ├── Artist 1/
    │   ├── Album 1/
    │   │   ├── Track 1.flac
    │   │   ├── Track 1.png       # Optional
    │   │   └── default.png       # Optional
    │   │
    │   ├── Track 2.mp3
    │   └── default.png           # Optional
    │
    ├── Track 3.ogg
    ├── default.png               # Optional
    ├── metadata.json             # Created automatically
    └── metadata*.json            # Automatically merged into metadata.json
```

