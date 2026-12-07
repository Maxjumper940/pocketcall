<!-- DRAFT for CurseForge — not published. Same text as Modrinth; CurseForge category: Server Utility / Cosmetic. -->
**Summary:** FaceTime-style video calls in Minecraft. A phone on your HUD shows the other player's game view or webcam, with optional private voice via Simple Voice Chat.

# 📱 PocketCall

Call your friends right inside the game. A red phone pops up in the corner of your screen — tilted, bobbing as you
walk — and shows whoever you're talking to.

### What it does
- **Video calls between players.** Share your game view, or turn on your webcam if you want.
- **iPhone-style phone UI.** Contacts with player heads, ringing screen, accept/decline, in-call controls and a red hang-up button.
- **Private voice** when the server runs Simple Voice Chat — each call gets its own hidden voice group.
- **Works across a network** with the optional Velocity add-on.
- **Privacy first.** Webcam is off until you pick it, a red LIVE/CAM dot shows whenever you're sending video,
  and video only goes to the person you're calling. Nothing is saved.

### Requirements
- Client: Fabric Loader + Fabric API, Minecraft 26.3.
- Server: the **PocketCall Paper plugin** (and optionally Simple Voice Chat, and the Velocity add-on for networks).
  The mod does nothing on servers without the plugin.

### How to use
Press **P** to open your phone, tap the green button next to a player, or type `/call <player>`.
Press **P** to answer. `/hangup` ends the call.

### Notes
- Both players need the mod. Bedrock players (Geyser) can't use it.
- Webcam works on Windows, Linux x64 and Intel Macs. Game view works everywhere.

**Categories:** Social, Utility · **Environment:** Client required, server plugin required · **License:** MIT
