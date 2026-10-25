package com.example.domain.credits

/**
 * Lightweight local credit model and mock-ready ad abstraction (PRD Section 5).
 *
 * Policy:
 * - Users start with 1 free analysis credit per session/period.
 * - Credit allowance is checked only when starting engine analysis (Phase 5/8), never when
 *   opening the app, viewing PGNs, or navigating moves.
 * - Forgiving fallback rule: if a rewarded ad fails to load, cannot play, or is blocked,
 *   1 fallback free credit is granted transparently without claiming an ad was watched.
 */
data class AnalysisCreditState(
  val availableCredits: Int = 1,
  val freeAllowanceUsed: Boolean = false,
  val lastStatusMessage: String? = null,
)

sealed interface RewardedAdOutcome {
  data object RewardEarned : RewardedAdOutcome
  data class FallbackGranted(val reason: String) : RewardedAdOutcome
  data object UserCancelled : RewardedAdOutcome
}

interface RewardedAdProvider {
  suspend fun requestRewardedCredit(): RewardedAdOutcome
}

/**
 * Local-first implementation of [RewardedAdProvider] following the PRD's forgiving fallback policy:
 * Because no external ad SDK or network ad inventory is configured in this offline-first build,
 * requesting a rewarded credit transparently grants +1 fallback free credit and reports the
 * exact reason without pretending a commercial video ad was played.
 */
class LocalFallbackRewardedAdProvider : RewardedAdProvider {
  override suspend fun requestRewardedCredit(): RewardedAdOutcome {
    return RewardedAdOutcome.FallbackGranted(
      reason = "Rewarded ad inventory is unavailable in offline mode. Granted +1 fallback analysis credit.",
    )
  }
}
