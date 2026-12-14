package com.sandos.rider.data.offline

import com.sandos.rider.PlatformQueueStorage
import java.io.File

/** JVM/Android convenience factory preserving direct `OfflineActionQueue(File(...))` call sites and unit tests. */
fun OfflineActionQueue(file: File): OfflineActionQueue =
    OfflineActionQueue(PlatformQueueStorage(file))
