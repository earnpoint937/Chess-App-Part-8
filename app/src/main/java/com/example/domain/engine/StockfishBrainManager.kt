package com.example.domain.engine

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Manages the extraction and validation of the official Stockfish 19 NNUE neural network file
 * (`nn-1a298aa575a0.nnue`, exactly 98,511,183 bytes).
 */
object StockfishBrainManager {
  const val BRAIN_FILE_NAME = "nn-1a298aa575a0.nnue"
  const val EXPECTED_BRAIN_SIZE_BYTES = 98511183L
  const val PREPARING_MESSAGE = "Preparing engine (first run only)"

  fun getEngineDir(context: Context): File {
    return File(context.filesDir, "engine")
  }

  fun getBrainFile(engineDir: File): File {
    return File(engineDir, BRAIN_FILE_NAME)
  }

  /**
   * Prepares the NNUE brain file in [engineDir]. If missing or size != [EXPECTED_BRAIN_SIZE_BYTES],
   * copies from [openAssetStream] to a temporary file in [engineDir] and renames it.
   * Ensures no half-written file is ever left as the final file, handles low storage with
   * a friendly error, and runs cleanly off the UI thread.
   */
  fun ensureBrainFile(
    engineDir: File,
    openAssetStream: () -> InputStream,
    freeSpaceBytes: Long = engineDir.freeSpace,
  ): File {
    if (!engineDir.exists()) {
      engineDir.mkdirs()
    }

    val targetFile = File(engineDir, BRAIN_FILE_NAME)
    if (targetFile.exists() && targetFile.length() == EXPECTED_BRAIN_SIZE_BYTES) {
      return targetFile
    }

    // Check available storage space: needs ~98.5 MB plus a 5 MB margin
    val minRequiredSpace = EXPECTED_BRAIN_SIZE_BYTES + (5L * 1024L * 1024L)
    if (freeSpaceBytes in 1 until minRequiredSpace) {
      throw IOException(
        "Insufficient storage space to prepare chess engine network file (needs ~99 MB free space)."
      )
    }

    val tempFile = File(engineDir, "$BRAIN_FILE_NAME.tmp.${System.nanoTime()}")
    try {
      openAssetStream().use { input ->
        tempFile.outputStream().use { output ->
          val buffer = ByteArray(65536)
          var bytesRead: Int
          while (input.read(buffer).also { bytesRead = it } != -1) {
            output.write(buffer, 0, bytesRead)
          }
          output.flush()
        }
      }

      val writtenSize = tempFile.length()
      if (writtenSize != EXPECTED_BRAIN_SIZE_BYTES) {
        tempFile.delete()
        throw IOException(
          "Neural network file copy failed: expected $EXPECTED_BRAIN_SIZE_BYTES bytes, but got $writtenSize bytes."
        )
      }

      // Remove existing corrupt target before renaming
      if (targetFile.exists()) {
        targetFile.delete()
      }

      val renameSuccess = tempFile.renameTo(targetFile)
      if (!renameSuccess) {
        tempFile.copyTo(targetFile, overwrite = true)
        tempFile.delete()
      }

      if (!targetFile.exists() || targetFile.length() != EXPECTED_BRAIN_SIZE_BYTES) {
        targetFile.delete()
        throw IOException("Failed to establish final brain file at ${targetFile.absolutePath}")
      }

      return targetFile
    } catch (e: Throwable) {
      if (tempFile.exists()) {
        runCatching { tempFile.delete() }
      }
      throw if (e is IOException) e else IOException("Failed to prepare engine neural network: ${e.message}", e)
    }
  }
}
