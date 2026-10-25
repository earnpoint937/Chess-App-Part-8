package com.example

import com.example.domain.engine.StockfishBrainManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

class StockfishBrainManagerTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  private class ZeroDummyInputStream(private val totalBytes: Long) : InputStream() {
    private var remaining = totalBytes
    override fun read(): Int {
      if (remaining <= 0) return -1
      remaining--
      return 0
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (remaining <= 0) return -1
      val toRead = minOf(len.toLong(), remaining).toInt()
      b.fill(0, off, off + toRead)
      remaining -= toRead
      return toRead
    }
  }

  @Test
  fun `copies brain file when missing`() {
    val engineDir = tempFolder.newFolder("engine_missing")
    val targetFile = File(engineDir, StockfishBrainManager.BRAIN_FILE_NAME)
    assertFalse(targetFile.exists())

    var streamOpened = false
    val result = StockfishBrainManager.ensureBrainFile(
      engineDir = engineDir,
      openAssetStream = {
        streamOpened = true
        ZeroDummyInputStream(StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES)
      },
      freeSpaceBytes = 500L * 1024L * 1024L,
    )

    assertTrue(streamOpened)
    assertTrue(result.exists())
    assertEquals(StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES, result.length())
    assertEquals(targetFile.absolutePath, result.absolutePath)
  }

  @Test
  fun `skips copying when size is right`() {
    val engineDir = tempFolder.newFolder("engine_valid")
    val targetFile = File(engineDir, StockfishBrainManager.BRAIN_FILE_NAME)

    // Pre-create file with exact expected size
    RandomAccessFile(targetFile, "rw").use { raf ->
      raf.setLength(StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES)
    }
    assertEquals(StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES, targetFile.length())

    var streamOpened = false
    val result = StockfishBrainManager.ensureBrainFile(
      engineDir = engineDir,
      openAssetStream = {
        streamOpened = true
        throw IllegalStateException("Stream should not be opened when file already exists with correct size")
      },
      freeSpaceBytes = 500L * 1024L * 1024L,
    )

    assertFalse("Should not open asset stream when valid file exists", streamOpened)
    assertTrue(result.exists())
    assertEquals(StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES, result.length())
  }

  @Test
  fun `re-copies when size is wrong`() {
    val engineDir = tempFolder.newFolder("engine_corrupt")
    val targetFile = File(engineDir, StockfishBrainManager.BRAIN_FILE_NAME)

    // Pre-create file with corrupt / incorrect size
    targetFile.writeText("corrupt truncated data")
    assertTrue(targetFile.length() != StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES)

    var streamOpened = false
    val result = StockfishBrainManager.ensureBrainFile(
      engineDir = engineDir,
      openAssetStream = {
        streamOpened = true
        ZeroDummyInputStream(StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES)
      },
      freeSpaceBytes = 500L * 1024L * 1024L,
    )

    assertTrue("Stream must be opened to re-copy corrupted file", streamOpened)
    assertTrue(result.exists())
    assertEquals(StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES, result.length())
  }

  @Test
  fun `no half-written final file on failure`() {
    val engineDir = tempFolder.newFolder("engine_partial_failure")
    val targetFile = File(engineDir, StockfishBrainManager.BRAIN_FILE_NAME)
    assertFalse(targetFile.exists())

    try {
      StockfishBrainManager.ensureBrainFile(
        engineDir = engineDir,
        openAssetStream = {
          object : InputStream() {
            private var count = 0
            override fun read(): Int {
              if (count++ > 5000) throw IOException("Simulated network/disk disconnect mid-copy")
              return 42
            }
          }
        },
        freeSpaceBytes = 500L * 1024L * 1024L,
      )
      fail("Expected IOException on partial stream failure")
    } catch (_: IOException) {
      // Expected
    }

    // Verify target file was never created or left in a partial state
    assertFalse("Target file must not exist after failure", targetFile.exists())
    val remainingFiles = engineDir.listFiles()?.filter { it.name.startsWith(StockfishBrainManager.BRAIN_FILE_NAME) } ?: emptyList()
    assertTrue("No leftover partial tmp files should remain: $remainingFiles", remainingFiles.isEmpty())
  }

  @Test
  fun `handles low storage with friendly error`() {
    val engineDir = tempFolder.newFolder("engine_low_storage")
    try {
      StockfishBrainManager.ensureBrainFile(
        engineDir = engineDir,
        openAssetStream = { ZeroDummyInputStream(StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES) },
        freeSpaceBytes = 10L * 1024L * 1024L, // Only 10 MB free
      )
      fail("Expected low storage IOException")
    } catch (e: IOException) {
      assertTrue("Error message should mention storage", e.message?.contains("storage", ignoreCase = true) == true)
    }
  }
}
