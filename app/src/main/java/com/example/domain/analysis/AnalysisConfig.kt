package com.example.domain.analysis

/**
 * Strategy configuration for single-pass game review analysis.
 *
 * Every position of the game is analyzed once with MultiPV 3, sending:
 * `go depth D movetime T`
 * The engine stops at whichever comes first: depth D reached, or time T used.
 * Results are cached by FEN, depth, time, and MultiPV.
 */
data class AnalysisConfig(
  val baseTimeSeconds: Float = 1.0f,
  val baseTargetDepth: Int = 15,
  val winPercentLossThreshold: Double = 5.0,
  val reviewMultiPv: Int = 3,
)
