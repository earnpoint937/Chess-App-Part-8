# Chess Analysis — Game Review & Move Classification Method (`REVIEW_METHOD.md`)

This document specifies the mathematical models, open-source references, opening-book integration, tunable configuration (`ReviewClassificationConfig`), Static Exchange Evaluation (`SEE`) sacrifice verification, and deterministic single-pass classification rules used by the Game Review engine.

---

## 1. Authoritative Sources & Licenses

1. **Lichess Accuracy Model (`lichess-org/lila`)**:
   - Reference page: <https://www.lichess.org/page/accuracy>
   - Source code: `modules/analyse/src/main/AccuracyPercent.scala` and `modules/tree/src/main/Advice.scala` in <https://github.com/lichess-org/lila>.
2. **Chess.com Classification V2 (Expected Points Model)**:
   - Reference article: <https://support.chess.com/en/articles/8572705-how-are-moves-classified-what-is-a-blunder-or-brilliant-and-etc>
   - Cutoff table extracted directly from the official Chess.com Expected Points specification (Section 5 below), combined with Lichess `MateSequence` handling (`MateCreated`, `MateLost`) from `Advice.scala`.
3. **Lichess Chess Openings Dataset (`lichess-org/chess-openings`)**:
   - Source repository: <https://github.com/lichess-org/chess-openings> (`a.tsv`, `b.tsv`, `c.tsv`, `d.tsv`, `e.tsv` — 3,865 canonical ECO opening lines with precomputed UCI move sequences and 4-field EPD strings).
   - Bundled asset path: `app/src/main/assets/openings/lichess_openings.tsv`
   - **License Verification**: Released under the **CC0 1.0 Universal (CC0 Public Domain Dedication)** (<https://creativecommons.org/publicdomain/zero/1.0/>). Safe for bundling and distribution without restriction.

---

## 2. Decoupled Review Strategy (`AnalysisEngine` & `AnalysisConfig`), Caching & Thread Management

1. **Engine Decoupling**:
   - The game review strategy is fully independent of any engine implementation, residing entirely within the domain/analysis layer using `AnalysisConfig` and the `AnalysisEngine` interface.
   - The interface exposes: `name`, `version`, `maxDepth` (30), and `supportsMultiPV` (true).

2. **Smart Analysis (Default: ON)**:
   - **Pass 1 (quick triage)**: Analyzes every position of the game with `MultiPV = 1`, limited by time per move (`go movetime <millis>`), with **NO minimum depth**. Default time per move is **1.0 s** (configurable 0.3 s to 10.0 s). Positions with only one legal move are detected as forced and skipped from engine search.
   - **Pass 2 (deep dive)**: Re-analyzes only **critical positions** with `MultiPV = 3` and **2.5x** the per-move time.
     A position is critical if ANY of the following hold:
     - Win% loss of the played move $> 5.0\%$
     - Evaluation changes sides (win% crosses 50.0%)
     - Forced mate appears or disappears
     - The played move is the engine's best and is a sacrifice or only-move (potential Brilliant or Great)
     - Positions immediately before or after these critical moves (to ensure correct context for Miss and Great classifications).
     All non-critical positions retain their pass 1 result. After pass 2, move labels and accuracy are recomputed from the final combined results.

3. **Smart Analysis OFF (Uniform Mode)**:
   - Executes ONE uniform pass over every position using the full user setting (`Time` or `Depth`), with `MultiPV = 3` on every position.
   - Depth mode honors requested depth $N$ (default 15 ply, range 6 to 30) exactly via `go depth N` with a 30 s safety cap per move.

4. **MultiPV-Aware Result Cache**:
   - Every result is cached by position FEN + search settings.
   - A cached result with `MultiPV = 3` can fulfill a subsequent `MultiPV = 1` request without searching again.
   - Positions are never analyzed twice under matching or subsuming settings.

5. **Thread Management**:
   - During active review execution (board locked), the engine sets `Threads = Runtime.getRuntime().availableProcessors()` to maximize throughput.
   - When the review ends normally, is cancelled, or fails with an error, the previous default thread allocation (default 2) is restored in a strict `finally` block.
   - Hash is maintained at 64 MB.

6. **Progress Card & Diagnostics**:
   - The locked review overlay displays `"Analyzing X of Y"` and `"about N min left"` (calculated as average elapsed time so far $\times$ positions remaining), accompanied by a responsive `"Cancel"` action.
   - Upon review completion, a comprehensive diagnostic line is logged and available via the Settings "Copy diagnostic info" button:
     `Review Log: mode=(Smart Analysis|Uniform), total=N, forced_skipped=N, pass_2_count=N, total_seconds=X.XXs, avg_seconds_per_pos=X.XXXs, threads=N`.

7. **Evaluation Display Formatting (`formatEvalForDisplay`)**:
   - Evaluated as `formatEvalForDisplay(cp, mate)`:
     - Mate scores: `M<N>` (e.g., `M3`) or `-M<N>` (e.g., `-M5`).
     - Centipawn scores: formatted to two decimal places (e.g., `+0.69`, `-5.77`).
     - Clamped display: values with absolute centipawn magnitude $\ge 1000$ ($\ge 10.00$ pawns) display as `+10` or `-10`.
   - Used uniformly for visual numbers (eval bar label, review message chip, graph labels, manual board lines) while preserving exact underlying mathematical values for win%, accuracy, labels, and graph curves.

---

## 3. Win Percentage (`Win%`) & Mate Score Mapping

All engine scores are stored in White's perspective and converted to the **mover's perspective** (`moverCp = +whiteCp` for White, `-whiteCp` for Black).

### 3.1 Centipawn to Win% Formula
For a centipawn evaluation $\text{cp}$ from the mover's perspective:
$$\text{Win\%}(\text{cp}) = 50 + 50 \cdot \left(\frac{2}{1 + \exp(-0.00368208 \cdot \text{cp})} - 1\right)$$

Reference checkpoints:
- $\text{cp} = 0 \implies 50.00\%$
- $\text{cp} = 100 \implies 59.10\%$ ($\approx 59.1\%$)
- $\text{cp} = 300 \implies 75.12\%$ ($\approx 75\%$)

### 3.2 Mate Score Mapping
Mate scores (`EvaluationScore.MateIn`) are mapped consistently from the mover's perspective:
- **Forced mate for mover** ($\text{moverMate} > 0$): $\text{Win\%} = 100.0\%$ (Expected Points $= 1.00$).
- **Forced mate against mover** ($\text{moverMate} < 0$): $\text{Win\%} = 0.0\%$ (Expected Points $= 0.00$).

### 3.3 Win% Loss & Expected Points Lost
$$\text{winLoss} = \max\left(0.0,\; \text{Win\%}_{\text{before}} - \text{Win\%}_{\text{after}}\right)$$
$$\text{expectedPointsLost} = \frac{\text{winLoss}}{100.0} \in [0.00, 1.00]$$

---

## 4. Move Accuracy & Game Accuracy (`lila` `AccuracyPercent.scala`)

### 4.1 Per-Move Accuracy
Per-move accuracy is computed from $\text{winLoss} \in [0, 100]$ and clamped to $[0.0, 100.0]$:
$$\text{MoveAccuracy}(\text{winLoss}) = \text{clamp}\left(103.1668 \cdot \exp(-0.04354 \cdot \text{winLoss}) - 3.1669,\; 0.0,\; 100.0\right)$$

Reference checkpoints:
- $\text{winLoss} = 0 \implies 100.00\%$
- $\text{winLoss} = 10 \implies 63.58\%$ ($\approx 64\%$)
- $\text{winLoss} = 20 \implies 40.02\%$ ($\approx 40\%$)
- $\text{winLoss} = 30 \implies 24.78\%$ ($\approx 25\%$)

### 4.2 Game Accuracy (Volatility-Weighted Mean + Harmonic Mean)
Following `AccuracyPercent.scala` in `lichess-org/lila`:
1. **Sliding Window Size**:
   $$W = \text{clamp}\left(\lfloor N / 10 \rfloor,\; 2,\; 8\right)$$
   where $N$ is the total number of plies in the game.
2. **Windows & Volatility Weights**:
   - Let $w_0, w_1, \dots, w_N$ be the sequence of White-perspective win percentages for positions $P_0, P_1, \dots, P_N$.
   - The list of $N$ windows (one per ply) is constructed by taking $\max(0, \min(W, N + 1) - 2)$ copies of the initial window $[w_0, \dots, w_{\min(W, N+1)-1}]$ followed by all sliding windows of width $\min(W, N + 1)$ across $[w_0, \dots, w_N]$.
   - For each window $k$, its weight $v_k$ is the population standard deviation of the win percentages in that window, clamped to $[0.5, 12.0]$:
     $$v_k = \text{clamp}\left(\sigma(\text{window}_k),\; 0.5,\; 12.0\right)$$
3. **Exclusion of Book and Forced Moves**:
   - Moves classified as **Book** or **Forced** are excluded from accuracy aggregation (`countsInAccuracy = false`, `moveAccuracy = null`).
4. **Combined Accuracy per Player**:
   - For the set $S_c$ of counted plies by color $c \in \{\text{White}, \text{Black}\}$:
     $$\text{WeightedMean}_c = \frac{\sum_{i \in S_c} \text{MoveAccuracy}_i \cdot v_i}{\sum_{i \in S_c} v_i}$$
     $$\text{HarmonicMean}_c = \frac{|S_c|}{\sum_{i \in S_c} \frac{1}{\max(\text{MoveAccuracy}_i, 1.0)}}$$
     $$\text{GameAccuracy}_c = \text{clamp}\left(\frac{\text{WeightedMean}_c + \text{HarmonicMean}_c}{2.0},\; 0.0,\; 100.0\right)$$

---

## 5. Tunable Classification Config (`ReviewClassificationConfig`) & Single-Pass Rules

All thresholds are centralized in `ReviewClassificationConfig` (`MoveClassifier.kt`).

### 5.1 Extracted Chess.com Expected Points Cutoff Table
From <https://support.chess.com/en/articles/8572705-how-are-moves-classified-what-is-a-blunder-or-brilliant-and-etc>:

| Classification | Expected Points Lost (`[Lower, Upper]`) | Equivalent `winLoss` (`%`) | Config Field |
|---|---|---|---|
| **Best (`★`)** | `0.00` – `0.00` | `0.0%` (or matches `MultiPV 1` best move, tolerance `0.005`) | `bestMaxExpectedPointsLost = 0.005` |
| **Excellent (`✓+`)** | `0.00` – `0.02` | `(0.5%, 2.0%]` | `excellentMaxExpectedPointsLost = 0.02` |
| **Good (`✓`)** | `0.02` – `0.05` | `(2.0%, 5.0%]` | `goodMaxExpectedPointsLost = 0.05` |
| **Inaccuracy (`?!`)** | `0.05` – `0.10` | `(5.0%, 10.0%]` | `inaccuracyMaxExpectedPointsLost = 0.10` |
| **Mistake (`?`)** | `0.10` – `0.20` | `(10.0%, 20.0%]` | `mistakeMaxExpectedPointsLost = 0.20` |
| **Blunder (`??`)** | `0.20` – `1.00` | `(20.0%, 100.0%]` | `> mistakeMaxExpectedPointsLost` |

### 5.2 Deterministic Priority Order (Evaluated in One Pass per Ply)

1. **`BOOK`**:
   - The game starts from the standard starting position and the played move (or resulting 4-field EPD within the opening phase) matches an opening line or prefix in `lichess_openings.tsv`.
   - Not counted in Game Accuracy.
2. **`FORCED`**:
   - `positionBefore.legalMoves().size == 1` (only one legal move exists).
   - Not counted in Game Accuracy.
3. **Mate Sequence Overrides (`MateCreated` / `MateLost` from `lila` `Advice.scala`)**:
   - **Lost forced checkmate** (`evalBefore` had forced mate for mover, `evalAfter` no longer has forced mate for mover):
     - If `cpAfter > 999`: `INACCURACY`
     - If `cpAfter > 700`: `MISTAKE`
     - Otherwise: `BLUNDER`
   - **Allowed forced checkmate** (`evalBefore` was not forced mate against mover, `evalAfter` is forced mate against mover, and the move was not forced):
     - If `cpBefore < -999`: `INACCURACY`
     - If `cpBefore < -700`: `MISTAKE`
     - Otherwise: `BLUNDER`
4. **`BRILLIANT` (`!!`)**:
   - Best or near-best move (`isEngineTopMove || expectedPointsLost <= 0.015`).
   - Involves a **real material sacrifice verified by a Static Exchange Evaluation (`staticExchangeEvaluation`) check**:
     - Direct sacrifice: a non-pawn piece (`Knight`, `Bishop`, `Rook`, `Queen`) moves to `move.to` where `capturedValue < movingPieceValue` and `staticExchangeEvaluation(positionBefore, move) <= -150` cp (using least-valuable-attacker sequence with x-ray ray unblocking), OR
     - Indirect sacrifice: the move does not capture a piece of value $\ge 300$ cp and leaves another friendly non-pawn piece on `sq != move.to` where the opponent's static exchange gain increases from $< 150$ cp before the move to $\ge \text{capturedValue} + 150$ cp after the move.
   - **Never a plain trade or promotion** (`move.promotion == null`, `!isPlainTrade`).
   - Position afterwards is **not bad** (`winAfter >= 45.0%` and not allowing forced mate).
   - Mover was **not already completely winning** (`winBefore < 88.0%`, and if `MultiPV 2` exists, `winPercent(pv2) < 82.0%`).
5. **`GREAT` (`!`)**:
   - Best or near-best move (`isEngineTopMove || expectedPointsLost <= 0.01`) with `winAfter >= 45.0%`.
   - **Not an obvious recapture** (`!isObviousRecapture`: does not merely recapture on the exact same square where the opponent captured on the immediately preceding ply with non-negative SEE).
   - **Critical to the game**:
     - **Only good move**: `MultiPV 1` beats `MultiPV 2` by $\ge 15.0\%$ win probability (`pv1Win - pv2Win >= 15.0%`), OR
     - **Changes the result category** (`LOSING < 35%`, `EQUAL 35%..65%`, `WINNING > 65%`): either improves the mover's result category (`categoryAfter > categoryBefore` with `winAfter - winBefore >= 12.0%`) or preserves a higher result category where `MultiPV 2` drops into a lower result category (`categoryAfter > categorySecondBest` with `pv1Win - pv2Win >= 10.0%`).
6. **`BEST` (`★`)**:
   - Move matches Stockfish's `MultiPV 1` best move (`isEngineTopMove`) or `expectedPointsLost <= 0.005`.
7. **`EXCELLENT` (`✓+`)**:
   - `0.005 < expectedPointsLost <= 0.02`.
8. **`GOOD` (`✓`)**:
   - `0.02 < expectedPointsLost <= 0.05`.
9. **`MISS` (`×`)**:
   - The opponent just erred (`opponentPreviousWinLoss >= 10.0%`) or left a clear tactical shot (`onlyGoodMoveGap >= 15.0%` or `cpBefore >= 200`) giving the mover `winBefore >= 60.0%`, and the mover lets the chance go (`expectedPointsLost > 0.10`), landing in an equal/playable position (`winAfter in 28.0%..62.0%`) rather than blundering into a lost position.
10. **`INACCURACY` (`?!`)**:
    - `0.05 < expectedPointsLost <= 0.10`.
11. **`MISTAKE` (`?`)**:
    - `0.10 < expectedPointsLost <= 0.20`.
12. **`BLUNDER` (`??`)**:
    - `0.20 < expectedPointsLost <= 1.00`.

---

## 6. Output Model & Saved-Game Review Persistence

1. **Per-Move Output (`PlayedPly`)**:
   - `label` (`reviewClassification.displayName`), `reviewClassification`, `moveQuality`
   - `winPercentBefore`, `winPercentAfter`, `winPercentLoss`, `moveAccuracy` (`null` for `BOOK` and `FORCED`)
   - `bestAlternativeMove`, `bestAlternativeSan` (best move)
   - `move`, `san` (played move)
   - `multiPvLinesBefore` / `topLines` (top 3 Stockfish `PvLine` entries)
   - `evaluationBefore`, `evaluation` (White's perspective)
2. **Game-Level Output (`GameReviewSummary`)**:
   - `whiteAccuracy`, `blackAccuracy`, `whiteWeightedMeanAccuracy`, `whiteHarmonicMeanAccuracy`, `blackWeightedMeanAccuracy`, `blackHarmonicMeanAccuracy`
   - `whiteCounts`, `blackCounts`, `whiteClassificationCounts`, `blackClassificationCounts`
   - `positionEvaluationsWhitePerspective` ($P_0 \dots P_N$ evaluations from White's perspective)
   - `evalGraphPoints` (`List<EvalGraphPoint>` with `plyIndex`, `moveNumber`, `san`, `evaluationWhitePerspective`, `whiteCentipawns`, `whiteWinPercent`, `classification`)
   - `detectedOpening` (`OpeningEntry`) and `openingName` (`"ECO: Name"`)
   - `keyMoments` (`List<PlayedPly>`)
3. **Saved Game Persistence (`SavedGamesRepository`)**:
   - Finished reviews are persisted with their `SavedGame` (`savedGame.savedReview`) via `SavedGamesRepository.saveGameReview(gameId, reviewSummary)` and automatically restored when reopening the game.
