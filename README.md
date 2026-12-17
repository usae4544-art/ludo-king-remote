# Ludo King + Pairing Code Remote Controller

Full **Ludo King** mobile game (Pass & Play + Vs Computer AI Bots, 2/3/4 Players) with a built-in **Phone 2 Remote Dice Controller** paired via a **6-digit Pairing Code** over Internet (Mobile Data / Wi-Fi) or local LAN WebSocket.

## Features

- **Full Ludo King Gameplay**:
  - Classic 15×15 board with Red, Green, Yellow, and Blue quadrants
  - 2, 3, or 4 Players (`Pass & Play` or `Vs Computer` AI bots)
  - Safe start tiles and star tiles, bonus turn on 6 / capture / home finish, optional 3 consecutive sixes forfeit rule
  - Step-by-step pawn hopping animations, clustered same-tile pawn offsets, animated dice, and synthesized Web Audio sound effects
- **Discreet Pairing Code on Phone 1**:
  - Board looks 100% standard Ludo King with zero visible remote banners
  - Long-press **Settings ⚙️** (600ms) or **triple-tap the Crown 👑** header (or triple-tap the version text in Settings) to peek/copy/rotate your 6-digit Pairing Code
- **Remote Controller Mode on Phone 2**:
  - Open the same app on Phone 2 → tap **Remote Controller (Phone 2)** → enter the 6-digit Pairing Code → **Connect**
  - Shows live match status (`Connected`, `[all - 3 players]` or `[single: color - 3 players]`), 4 color squares highlighting active turn, `[COLOR] [NOW]` / `[COLOR] [VALUE]` / `Wait`, and `1`–`6` dice buttons
  - Tap any color square to lock onto a single player's turns or tap `All` to control every player's roll

## Commands

```bash
pnpm test          # Run Node unit & relay integration tests
pnpm build         # Build standalone HTML & Android WebView asset
pnpm start         # Run local HTTP + WebSocket server on port 8765
```
