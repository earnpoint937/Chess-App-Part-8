package com.example.domain.chess

/**
 * Documented move-quality classifications from the PRD (Section 4: Move quality and game review).
 * Uses non-emoji symbolic notation and custom asset filenames for the 9 board/review badge categories.
 */
enum class MoveQuality(
  val displayName: String,
  val badgeSymbol: String,
  val assetFilename: String,
) {
  BRILLIANT("Brilliant", "!!", "brilliant.webp"),
  GREAT("Great", "!", "great.webp"),
  BEST("Best", "★", "best.webp"),
  EXCELLENT("Excellent", "✓+", "excellent.webp"),
  GOOD("Good", "✓", "good.webp"),
  BOOK("Book", "Book", "book.webp"),
  INACCURACY("Inaccuracy", "?!", "inaccuracy.webp"),
  MISTAKE("Mistake", "?", "mistake.webp"),
  MISS("Miss", "×", "miss.webp"),
  BLUNDER("Blunder", "??", "blunder.webp"),
}

/**
 * Complete single-pass move classification used by the Game Review engine (`docs/REVIEW_METHOD.md`).
 * Includes [BOOK] and [FORCED] (which are excluded from Game Accuracy calculations) in addition
 * to the evaluated [MoveQuality] categories.
 */
enum class ReviewMoveClassification(
  val displayName: String,
  val symbol: String,
  val countsInAccuracy: Boolean,
  val badgeQuality: MoveQuality?,
) {
  BOOK("Book", "Book", countsInAccuracy = false, badgeQuality = MoveQuality.BOOK),
  FORCED("Forced", "□", countsInAccuracy = false, badgeQuality = null),
  BRILLIANT("Brilliant", "!!", countsInAccuracy = true, badgeQuality = MoveQuality.BRILLIANT),
  GREAT("Great", "!", countsInAccuracy = true, badgeQuality = MoveQuality.GREAT),
  BEST("Best", "★", countsInAccuracy = true, badgeQuality = MoveQuality.BEST),
  EXCELLENT("Excellent", "✓+", countsInAccuracy = true, badgeQuality = MoveQuality.EXCELLENT),
  GOOD("Good", "✓", countsInAccuracy = true, badgeQuality = MoveQuality.GOOD),
  INACCURACY("Inaccuracy", "?!", countsInAccuracy = true, badgeQuality = MoveQuality.INACCURACY),
  MISTAKE("Mistake", "?", countsInAccuracy = true, badgeQuality = MoveQuality.MISTAKE),
  MISS("Miss", "×", countsInAccuracy = true, badgeQuality = MoveQuality.MISS),
  BLUNDER("Blunder", "??", countsInAccuracy = true, badgeQuality = MoveQuality.BLUNDER);

  companion object {
    fun fromMoveQuality(quality: MoveQuality): ReviewMoveClassification = when (quality) {
      MoveQuality.BRILLIANT -> BRILLIANT
      MoveQuality.GREAT -> GREAT
      MoveQuality.BEST -> BEST
      MoveQuality.EXCELLENT -> EXCELLENT
      MoveQuality.GOOD -> GOOD
      MoveQuality.BOOK -> BOOK
      MoveQuality.INACCURACY -> INACCURACY
      MoveQuality.MISTAKE -> MISTAKE
      MoveQuality.MISS -> MISS
      MoveQuality.BLUNDER -> BLUNDER
    }
  }
}

