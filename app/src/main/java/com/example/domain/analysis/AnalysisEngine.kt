package com.example.domain.analysis

import com.example.domain.chess.ChessPosition
import com.example.domain.engine.EngineAnalysisResult
import com.example.domain.engine.EngineSearchSettings

/**
 * Engine interface for review and position analysis.
 * Exposes engine name, version, maxDepth, and supportsMultiPV so the review strategy
 * is completely decoupled from any specific engine implementation.
 */
interface AnalysisEngine {
  val name: String
  val version: String
  val maxDepth: Int
  val supportsMultiPV: Boolean

  suspend fun analyzePosition(
    position: ChessPosition,
    settings: EngineSearchSettings,
    useCache: Boolean = true,
  ): Result<EngineAnalysisResult>

  fun setThreads(threads: Int) {}
  fun restoreDefaultThreads() {}
}
