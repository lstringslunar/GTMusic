# GTMusic

**GTMusic** is a GTNH add-on that introduces GT-styled in-game music players, bringing customizable music playback to your Minecraft world.

Single Blocks:  
<img width="512" alt="Single Blocks" src="https://github.com/user-attachments/assets/89264dd5-b009-4c6d-a073-2082e7b64cbe" />  
GUI:  
<img width="512" alt="image" src="https://github.com/user-attachments/assets/b0e7409d-53a1-42b3-8e09-04a4c326874e" />  


## Features

- **Synchronized Playback:** Server keeps music synchronized across the world. Audio files are stored and played locally by each client. Players can only hear tracks they have.
- **Custom Playlists & Playback Controls:** Manage your music library and playback through the machine GUI.
- **Spatial Audio:** Toggle 3D sound and configure playback distances.
- **Multiple Tiers:** Available from LV to IV.
- **Multiple Audio Formats:** Supports FLAC, MP3, Opus, OGG Vorbis, and WAV.

## Required Dependencies:

- GT5-Unofficial (GTNH fork)
- ModularUI 2 (≥2.3.98)

## Supported Audio Codecs

| Codec | Extension | Implementation | License | Bundled |
|---|---|---|---|---|
| FLAC | `*.flac` | jFLAC | See upstream (`LICENSE-jFLAC.md`) | ✓ |
| MP3 | `*.mp3` | JLayer | LGPL 2.1 | ✓ |
| Opus | `*.opus` | Concentus + Custom parser | BSD 3-Clause | ✓ |
| Ogg Vorbis | `*.ogg` | Paulscode CodecJOrbis | See upstream| ✗ |
| WAV | `*.wav` | Paulscode CodecWav | See upstream | ✗ |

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

Example Music Pack: [link](https://github.com/lstringslunar/GTMusic/releases/download/0.1.0/example-music-pack.zip)


## Not Yet Implemented

- [ ] Support more audio formats
- [ ] Server side audio hosting/streaming
- [ ] Headphones
- [ ] Portable music player
- [ ] Range Projection
- [ ] Source Priority
