# PocketCall

FaceTime-style video calls inside Minecraft: Java Edition. Press **P** and your character pulls a red phone out
into their main hand (first person, replacing the held item visually only, your inventory is never touched). It shows the person you're calling — either their **game view** or,
if they opt in, their **webcam**. Calls can get private voice through Simple Voice Chat.

| Part | File | Where it goes |
|---|---|---|
| Client mod (Fabric) | `PocketCall-Fabric-<ver>.jar` | every player's `mods/` folder (needs Fabric API) |
| Server plugin (Paper) | `PocketCall-Paper-<ver>.jar` | `plugins/` on each Paper server |
| Proxy add-on (Velocity, optional) | `PocketCall-Velocity-<ver>.jar` | `plugins/` on the Velocity proxy, for cross-server calls |

**This branch (`mc-1.21.11`) targets Minecraft 1.21.11**: Fabric Loader 0.20.1+, Fabric API 0.141.7+1.21.11 (Mojang mappings), Paper 1.21.11, Velocity 3.4+ (API 3.5.1), Java 21.
The Minecraft 26.3 version lives on `main`.

## Features
- Press **P** (rebindable) and you hold the phone up in your **off hand**, arm stretched out, screen facing you
  (render only: your inventory is never touched). While it's out you get a mouse cursor and you're "on your
  phone": no attacking, mining, placing or hotbar scrolling. **P** or **Esc** puts it away; a call keeps going.
  (Vanilla's Social Interactions is also on P by default; the phone takes that key press.)
- Home screen with your name, head and clock, and apps: **Phone** (every online player, live as people join or
  leave, marked "Can call" when they have the mod; across the network in proxy mode), **Messages** (simple
  texts relayed by the server, never stored) and **Settings**.
- Incoming calls pull the phone out with a FaceTime-style screen (accept / decline, note-block ringtone).
- **Selfie camera (default):** the other person sees *you*: your own skin and model, facing them, head turning
  as you move your mouse. No pixels are uploaded for this; only two angles are sent. Other video sources: game
  view, webcam (opt-in), off.
- In-call: the other player's video fills the phone, your own preview sits in the corner, pill bar with
  camera on/off, switch source (game view / webcam / off) and a red end-call button.
- Video: about 320×240 JPEG at up to 12 fps (server-configurable), split into chunks under the vanilla
  32 KB serverbound payload limit.
- Privacy: webcam is **off by default** and only used after you pick it; a red **LIVE/CAM** dot is always shown
  in the top-right while anything is being sent. Video only goes to the person you're calling, is relayed in
  memory and never stored by the server.
- Optional Simple Voice Chat integration: each call gets a hidden, password-protected, isolated voice group.
  Without SVC, calls are video-only.
- Every message is configurable/translatable. No branding, works on any server.

## Server setup (single Paper server)
1. Drop `PocketCall-Paper.jar` into `plugins/` (optional: Simple Voice Chat for voice).
2. Restart. Edit `plugins/PocketCall/config.yml` if you want (fps, quality, sources, messages), then `/pocketcall reload`.
3. Players install the Fabric mod + Fabric API.

Commands: `/call <player>`, `/accept`, `/decline`, `/hangup`, `/pocketcall reload` (admin).
Permissions: `pocketcall.call` (default: everyone; only enforced when `require-permission: true`), `pocketcall.admin` (op).

## Network setup (Velocity)
1. Put `PocketCall-Velocity.jar` on the proxy and `PocketCall-Paper.jar` on every backend.
2. In every backend's `config.yml` set `proxy-mode: true` (the proxy then handles calls; backends only manage voice groups).
3. Proxy settings live in `plugins/pocketcall/pocketcall.properties`.
- Calls work between players on different backends (video). Voice only works when both are on the same backend,
  because Simple Voice Chat is per-server.
- By default a call ends when either player switches server (`end-call-on-server-switch`).
- Only enable `proxy-mode` when the proxy add-on is really installed.

## Client settings
`config/pocketcall.json`: `videoSource` (0 off, 1 game view, 2 webcam), `maxFps`, `showSelfPreview`,
`hudScale`, `tilt`, `ringtone`. The video source can also be changed from the phone.

## Webcam notes
Webcam capture uses the bundled `webcam-capture` + BridJ libraries (about 1.3 MB). They support Windows and
Linux x64 and Intel macOS. Apple Silicon Macs and some Linux setups may show "Webcam unavailable" — game view still works.

## Building
```
gradle wrapper --gradle-version 9.8.2   # once: the wrapper jar isn't committed
./gradlew build                          # needs JDK 25
```
Outputs: `pocketcall-client/build/libs`, `pocketcall-paper/build/libs`, `pocketcall-velocity/build/libs`.
`tools/` contains the headless bot used for integration tests against a real Paper server.

## Protocol
Raw plugin messages on `pocketcall:main` (see `pocketcall-common/.../Protocol.java`). Protocol version 1.

## License
MIT
