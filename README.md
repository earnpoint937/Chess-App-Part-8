# Chess Analysis (Android)

An offline-first, board-first chess game review and position analysis application for Android built with Kotlin and Jetpack Compose.

---

## 1. Implemented Features

- **Design System & Appearance**:
  - Restrained architectural palette with **Light** as the default theme and full support for **Dark** and **System** modes.
  - Bundled local Google Fonts (`Plus Jakarta Sans` for UI hierarchy and `JetBrains Mono` for move notation, coordinates, and evaluation badges).
  - **10 Researched Board Themes** (`Tournament Green` default with `#EBECD0` / `#739552` squares and `#F5F682` / `#B9CA43` yellow-green highlights, plus `Classic Maple`, `Warm Walnut`, `Icy Sea`, `Classic Slate`, `Olive Forest`, `Coral Terracotta`, `Nordic Ice`, `Amethyst Dusk`, and `Carrara Marble`).
  - **8 Bundled Open-Source SVG Piece Sets**:
    - `Cburnett Classic` (Default, Lichess CC-BY-SA/GPL), `Merida Print`, `Alpha Classic`, `Gioco Wood`, `Companion Club`, `Kosal Modern`, `Leipzig Diagram`, and `MPChess Precision`, rendered directly from bundled `.svg` assets via `SvgAssetRenderer.kt`.
  - **9 Bundled Move-Quality SVG Badges** (`assets/badges/brilliant.svg` through `blunder.svg`).
- **Tokens, Credits & Forgiving Fallback Ads (`CreditsScreen`)**:
  - Compact tappable credit indicator pill near the Settings icon on the Home screen.
  - Dedicated **Credits & Ads** screen displaying available credits, free allowance status, and a **Watch Rewarded Ad (+1 Credit)** action.
  - Implements the PRD forgiving fallback rule: in offline/local builds where no commercial ad inventory is loaded, requesting a credit transparently grants +1 fallback analysis credit without pretending a video ad played.
- **Home Screen, Recent Games, and Favorites**:
  - **Analyze a Game** sheet supporting **Paste PGN** and **Import PGN File** (`.pgn` file picker).
  - **Start Analysis** opening a fresh interactive chessboard in the standard starting position.
  - Local **Recent Games** and **Favorites** persistence (`SavedGamesRepository`):
    - Automatically saves imported PGN games locally across app restarts.
    - Displays only genuine metadata present in the PGN (`White`, `Black`, `Result`, `Opening`, `Date`), omitting missing or `"?"` fields without inventing values.
    - **All Games** and **Favorites** filters, heart toggles, and delete confirmation dialog preserving favorited games when removed from Recent Games only.
- **Interactive Chessboard & Rules Engine**:
  - Full FIDE legal move generation (`ChessPosition.kt`) supporting castling (with check and transit-square attack restrictions), en passant (with pin checks), check, checkmate, stalemate, 50-move rule, and insufficient material detection.
  - Supports both **tap-to-move** and **drag-and-drop** piece movement on the 8x8 canvas board with theme-matched square highlights, inside-square rank/file coordinates, translucent legal-move dots, and capture rings.
  - **Pawn Promotion Chooser** dialog (`Queen`, `Rook`, `Bishop`, `Knight`) when a pawn reaches the promotion rank.
  - **Board Flip** toggle (`White` or `Black` at bottom) affecting both the chessboard and vertical evaluation bar.
- **Local Engine Architecture, UCI Protocol & Game Review**:
  - `UciProtocolParser.kt`: UCI command builder (`position`, `go depth ... movetime ...`), `info depth ... score cp/mate ... pv ...` parser, White-perspective score normalization, and `bestmove` resolver.
  - `LocalChessEngine.kt`:
    - **Stockfish 19 UCI (Native Binary, Default)**: Persistent warm UCI session manager (`Dispatchers.IO`) that executes `libstockfish.so` from `applicationInfo.nativeLibraryDir` (supporting both `arm64-v8a` and `armeabi-v7a`). Built from official Stockfish 19 source (tag `sf_19`, GPLv3, link: <https://github.com/official-stockfish/Stockfish/tree/sf_19>) with the official neural network `nn-1a298aa575a0.nnue`.
    - **Stockfish 19 Lite (Web Engine, Selectable)**: Bundled single-threaded WebAssembly engine powered by Stockfish.js (`stockfish-19-lite-single.js` and `stockfish-19-lite-single.wasm` from <https://github.com/nmrugg/stockfish.js>, GPLv3) loaded via AndroidX `WebViewAssetLoader` with strict security settings, running in a persistent warm session with crash isolation and recovery.
    - **Limited Fallback Engine**: Off-UI-thread (`Dispatchers.Default`) alpha-beta search used only when the native Stockfish 19 binary cannot run on the host CPU architecture and native engine is selected, clearly labeled `"Limited engine, results are approximate"`.
  - `MoveClassifier.kt`: Documented win-probability and centipawn-loss heuristic classifying moves into `Brilliant`, `Great`, `Best`, `Excellent`, `Good`, `Inaccuracy`, `Mistake`, `Miss`, and `Blunder`, computing per-side accuracy and tappable **Key Moments**.


---

## 2. Bundled & Custom Assets Architecture (`ChessAssetCatalog` & `SvgAssetRenderer`)

1. **Bundled Open-Source SVG Piece Sets** (`app/src/main/assets/pieces/<set>/`):
   - `cburnett/`, `merida/`, `alpha/`, `gioco/`, `companion/`, `kosal/`, `leipzig/`, `mpchess/` (12 `.svg` files per set: `white_king.svg` .. `black_pawn.svg`).
2. **Bundled Move-Quality Badges** (`app/src/main/assets/badges/`):
   - `brilliant.svg`, `great.svg`, `best.svg`, `excellent.svg`, `good.svg`, `inaccuracy.svg`, `mistake.svg`, `miss.svg`, `blunder.svg`.
3. **Stockfish 19 Engine & Neural Network (`nn-1a298aa575a0.nnue`)**:
   - Built from official Stockfish 19 source (tag `sf_19`, GPLv3, <https://github.com/official-stockfish/Stockfish/tree/sf_19>) for `arm64-v8a` and `armeabi-v7a` as `libstockfish.so`.
   - The official neural network `nn-1a298aa575a0.nnue` (98,511,183 bytes) is bundled in app assets, verified and loaded to `filesDir/engine/` at runtime.

---

## 3. Build, Lint, and Test Commands

- **Compile & assemble debug APK**:
  ```bash
  gradle assembleDebug
  ```
- **Run unit and Robolectric UI tests**:
  ```bash
  gradle :app:testDebugUnitTest
  ```
- **Run Android Lint**:
  ```bash
  gradle :app:lintDebug
  ```
