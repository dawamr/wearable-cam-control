package dev.wearcam.remote.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/**
 * "Kamera tidak di depan" diteruskan seketika, "di depan" baru sesudah bertahan [millis]: fokus kembali
 * ke kamera selagi animasi pembukaannya masih memperlihatkan layar lain.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<Boolean>.openAfter(millis: Long): Flow<Boolean> =
    distinctUntilChanged()
        .transformLatest { inFront ->
            if (inFront) delay(millis)
            emit(inFront)
        }.distinctUntilChanged()
