package com.example.domain.analysis

import com.example.domain.chess.ChessPosition
import com.example.domain.engine.EngineAnalysisResult
import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.LocalChessEngine

/**
 * Adapts [LocalChessEngine] to the [AnalysisEngine] interface.
 */
class LocalAnalysisEngineAdapter(
  val localChessEngine: LocalChessEngine,
) : AnalysisEngine {
  override val name: String
    get() = localChessEngine.getDetectedEngineName()

  override val version: String
    get() = "19"

  override val maxDepth: Int
    get() = 30

  override val supportsMultiPV: Boolean
    get() = true

  override suspend fun analyzePosition(
    position: ChessPosition,
    settings: EngineSearchSettings,
    useCache: Boolean,
  ): Result<EngineAnalysisResult> {
    return localChessEngine.analyzePosition(
      position = position,
      settings = settings,
      useCache = useCache,
    )
  }

  override fun setThreads(threads: Int) {
    runCatching {
      val field = LocalChessEngine::class.java.getDeclaredField("configuredThreads")
      field.isAccessible = true
      field.setInt(localChessEngine, threads)
    }
  }

  override fun restoreDefaultThreads() {
    runCatching {
      val sensible = localChessEngine.computeSensibleThreads()
      val field = LocalChessEngine::class.java.getDeclaredField("configuredThreads")
      field.isAccessible = true
      field.setInt(localChessEngine, sensible)
    }
  }
}
