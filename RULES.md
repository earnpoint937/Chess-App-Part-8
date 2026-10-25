# Chess Move Classification & Review Rules

This document specifies the mathematical formulas, threshold criteria, and classification rules implemented in the Chess Analysis engine, based on published algorithms from Lichess and Chess.com.

## 1. Win-Percentage Model (Lichess Logistic Curve)

Centipawn evaluations from Stockfish are converted to win percentages from the mover's perspective using the standard Lichess logistic winning probability formula:

$$\text{Win\%} = 50 + 50 \times \left(\frac{2}{1 + e^{-0.00368208 \times cp}} - 1\right)$$

- At $cp = 0$, $\text{Win\%} = 50.0\%$.
- Positive centipawns indicate an advantage for the side to move.
- Forced mate for the mover maps to $100.0\%$.
- Forced mate against the mover maps to $0.0\%$.

**Source References:**
- Lichess Lila codebase: `lila/modules/analyse/src/main/Advice.scala` (Winning chances formula)
- Lichess Accuracy documentation: [Lichess Game Accuracy & Win% Documentation](https://lichess.org/page/accuracy)

---

## 2. Accuracy Calculation (Lichess Lila Model)

Per-move accuracy is computed from the win-percentage loss:

$$\text{Move Accuracy} = \max\left(0.0, \min\left(100.0, 103.1668 \times e^{-0.04354 \times \Delta\text{Win\%}} - 3.1669\right)\right)$$

Game accuracy combines the volatility-weighted arithmetic mean with the harmonic mean across sliding ply windows:
- Book moves and Forced moves are excluded from accuracy scoring.
- Weighted mean uses position volatility (higher weight on volatile positions where errors matter more).
- Harmonic mean penalizes large single mistakes/blunders more heavily than slight inaccuracies.

---

## 3. Move Quality Classification & Thresholds

Win-percentage loss is defined as:
$$\Delta\text{Win\%} = \max(0.0, \text{Win\%}_{\text{best}} - \text{Win\%}_{\text{played}})$$

Thresholds for win% loss (in percentage points):

| Classification | Symbol | Threshold / Criteria |
|---|---|---|
| **Book** | 📖 | Recognized move from standard opening book (Lichess opening library) |
| **Forced** | ⏩ | Position had only 1 legal move available |
| **Best** | ★ | Matched the engine's top choice (MultiPV #1) or $\Delta\text{Win\%} \le 0.5\%$ |
| **Excellent** | 👍 | $\Delta\text{Win\%} \le 2.0\%$ |
| **Good** | ✓ | $\Delta\text{Win\%} \le 5.0\%$ |
| **Inaccuracy** | ⁈ | $5.0\% < \Delta\text{Win\%} \le 10.0\%$ |
| **Mistake** | ⁇ | $10.0\% < \Delta\text{Win\%} \le 20.0\%$ |
| **Blunder** | ⁇ | $\Delta\text{Win\%} > 20.0\%$ |

---

## 4. Special Rarity Classifications

### Great Move (!)
A critical move meeting one of the following criteria:
1. **The Only Good Move:** The engine's top move where the second-best engine move has a gap $\ge 15.0\%$ win-percentage drop, and the position is not already trivial ($Win\%_{after} \ge 45.0\%$).
2. **Result Category Shift:** A move that shifts the game from LOSING ($< 35\%$) or EQUAL ($35\%..65\%$) into WINNING ($> 65\%$), with a significant gap ($\ge 10.0\%$) over second-best choices.
3. Obvious recaptures and forced moves are excluded.

### Brilliant Move (!!)
A sound tactical move involving a genuine piece sacrifice:
1. Move must be the engine's best or near-best move ($\Delta\text{Win\%} \le 1.5\%$).
2. **Static Exchange Evaluation (SEE):** A material sacrifice of at least minor-piece value ($\ge 150$ centipawns) where the moving piece can be captured favorably by the opponent.
3. Position after the move is sound and not losing ($Win\%_{after} \ge 45.0\%$).
4. Position before the move was not already overwhelmingly winning ($Win\%_{before} \le 88.0\%$).

### Miss (✕)
An unpunished tactical opportunity:
1. The opponent made a noticeable error on the immediately preceding ply ($\ge 10.0\%$ win-percentage loss).
2. The player had a clear winning or punishing advantage before the move ($Win\%_{before} \ge 60.0\%$).
3. The player failed to find the punishing line ($\Delta\text{Win\%} \ge 10.0\%$), letting the opponent escape back toward equality ($Win\%_{after} \le 62.0\%$).

---

## 5. Source Links
- Lichess Accuracy & Win-Chance: <https://lichess.org/page/accuracy>
- Chess.com Game Review Terminology: <https://support.chess.com/en/articles/8572705-how-are-moves-classified-what-is-a-blunder-or-brilliant-and-etc>
- Lichess Scala Source (Advice.scala): <https://github.com/lichess-org/lila/blob/master/modules/analyse/src/main/Advice.scala>
