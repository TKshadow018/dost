package com.snigtus.dost

import android.app.Activity
import com.google.android.play.agesignals.AgeSignalsAccessRequest
import com.google.android.play.agesignals.AgeSignalsManagerFactory
import com.google.android.play.agesignals.AgeSignalsRequest
import com.google.android.play.agesignals.model.AgeSignalsStatus
import kotlinx.coroutines.tasks.await

internal sealed interface PlayAgeAccess {
    data object Underage : PlayAgeAccess
    data object Unknown : PlayAgeAccess
    data class SharedAgeRange(val lower: Int?, val upper: Int?) : PlayAgeAccess
}

internal fun ageSignalBlocksAccess(shared: Boolean, ageLower: Int?): Boolean =
    shared && ageLower != null && ageLower < MINIMUM_ACCOUNT_AGE

internal fun ageSignalCohort(lower: Int?, upper: Int?): DostAgeCohort? {
    if (lower != null && lower !in 0..MAX_PROFILE_AGE) return null
    if (upper != null && upper !in 0..MAX_PROFILE_AGE) return null
    if (lower != null && upper != null && upper < lower) return null
    return when {
        lower != null && lower >= ROMANCE_MINIMUM_AGE -> DostAgeCohort.ADULT
        lower != null && lower >= MINIMUM_ACCOUNT_AGE && upper != null && upper < ROMANCE_MINIMUM_AGE ->
            DostAgeCohort.TEEN
        else -> null
    }
}

internal class PlayAgeSignalsEligibility {
    suspend fun check(activity: Activity): PlayAgeAccess {
        val manager = AgeSignalsManagerFactory.create(activity.applicationContext)
        val access = manager.requestAgeSignalsAccess(
            AgeSignalsAccessRequest.builder()
                .setActivity(activity)
                .build()
        ).await()

        if (access.ageSignalsStatus() != AgeSignalsStatus.SHARED) return PlayAgeAccess.Unknown
        val signal = manager.checkAgeSignals(AgeSignalsRequest.builder().build()).await()
        return if (ageSignalBlocksAccess(true, signal.ageLower())) {
            PlayAgeAccess.Underage
        } else {
            PlayAgeAccess.SharedAgeRange(signal.ageLower(), signal.ageUpper())
        }
    }
}
