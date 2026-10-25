# Open-Source Licenses, Chess Engine & Piece Set Attributions

This document records the provenance, authorship, source repositories, and licensing terms for the bundled **Stockfish 19** chess engine and the 8 bundled chess piece sets in the application.

---

## 1. Stockfish 19 Chess Engine (GNU General Public License v3.0)

- **Component**: Stockfish 19 Android UCI Engine (built from official Stockfish 19 source tag `sf_19`, GPLv3, link: <https://github.com/official-stockfish/Stockfish/tree/sf_19>)
- **Official Neural Network (NNUE)**: `nn-1a298aa575a0.nnue` (bundled in app assets, loaded on first run)
- **Authors**: Tord Romstad, Marco Costalba, Joona Kiiski, Gary Linscott, and the Stockfish community
- **License**: GNU General Public License v3.0 (GPLv3) — full text bundled at `app/src/main/assets/licenses/STOCKFISH_GPLv3.txt`
- **Official Stockfish Source Repository**: <https://github.com/official-stockfish/Stockfish/tree/sf_19>
- **Application Source Code & GPLv3 Section 6 Written Offer**:
  This application is distributed under terms compatible with the GNU General Public License v3.0. The complete corresponding machine-readable source code for this application and the Stockfish 19 build automation is included in this repository and is available to any recipient under GPLv3 Section 6.

---

## 2. Stockfish 19 Lite WebAssembly Engine (Stockfish.js - GPLv3)

- **Component**: Stockfish 19 Lite (`stockfish-19-lite-single.js` and `stockfish-19-lite-single.wasm` in `app/src/main/assets/engine/`)
- **Authors**: Chess.com LLC and Nathan Rugg
- **Official Repository**: <https://github.com/nmrugg/stockfish.js>
- **License**: GNU General Public License v3.0 (GPLv3) — full license text bundled at `app/src/main/assets/licenses/STOCKFISH_JS_GPLv3.txt`
- **Description**: Single-threaded WebAssembly port of Stockfish 19 for mobile web engines without external NNUE dependency.

---

## 3. Bundled Piece Sets (10 Total)


The in-app Piece Set picker displays 10 piece sets (2 rows of 5 square cards) in the following order:

| Card / Position | Piece Set Name | Directory | Author / Origin | License | Commercial Play Store Allowed? |
|---|---|---|---|---|---|
| **1 (Default)** | **Meridian** | `assets/pieces/meridian/` | kmar (Martin Sedlák) • <https://github.com/kmar/chess_svg_piece_sets> | CC0 1.0 Universal / Public Domain | Yes |
| **2** | **Meridian Shaded** | `assets/pieces/meridian_shaded/` | kmar (Martin Sedlák) • <https://github.com/kmar/chess_svg_piece_sets> | CC0 1.0 Universal / Public Domain | Yes |
| **3** | **Cburnett Classic** [B] | `assets/pieces/cburnett/` | Colin M.L. Burnett | GPLv2+ / CC BY-SA 3.0 | Yes |
| **4** | **Merida Print** [C] | `assets/pieces/merida/` | Armando Hernandez Marroquin | GPLv2+ / CC BY-SA compatible | Yes |
| **5** | **Alpha Classic** [D] | `assets/pieces/alpha/` | Eric Bentzen / Lichess | GPLv2+ / CC BY-SA compatible | Yes |
| **6** | **Gioco Wood** [E] | `assets/pieces/gioco/` | Sad Knight / Lichess open assets | Open-source Vector Assets | Yes |
| **7** | **Companion Club** [F] | `assets/pieces/companion/` | Companion (Lichess piece set) | CC-BY-SA 3.0 / GPLv2+ compatible | Yes |
| **8** | **Kosal Modern** [G] | `assets/pieces/kosal/` | Kosal Sen / Lichess | GPLv3 / CC BY-SA 3.0 | Yes |
| **9** | **Leipzig Diagram** [H] | `assets/pieces/leipzig/` | Armando Hernandez Marroquin | Freeware / Open Font License | Yes |
| **10** | **MPChess Precision** [I] | `assets/pieces/mpchess/` | Maxime Chupin | GNU General Public License v3.0 or later (GPLv3+) | Yes |
