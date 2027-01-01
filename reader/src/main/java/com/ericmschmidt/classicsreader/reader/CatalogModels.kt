package com.ericmschmidt.classicsreader.reader

import com.ericmschmidt.classicsreader.data.WorkInfo

/** Grouped Library browse view: works already readable offline vs. works available to download. */
data class LibrarySections(
    val onDevice: List<WorkInfo>,
    val availableToDownload: List<WorkInfo>,
)

/** Android [WorkInfo] adapter over [GenericWorkPartitioner] from `:shared:core`. */
object LibrarySectionPartitioner {
    fun partition(
        works: List<WorkInfo>,
        downloadStates: Map<String, BookDownloadState>,
    ): LibrarySections {
        val result = GenericWorkPartitioner.partition(
            works = works,
            downloadStates = downloadStates,
            idOf = { it.id },
            isBundledOf = { it.isBundled },
        )
        return LibrarySections(onDevice = result.onDevice, availableToDownload = result.availableToDownload)
    }

    fun isOnDevice(work: WorkInfo, state: BookDownloadState?): Boolean =
        GenericWorkPartitioner.partition(
            works = listOf(work),
            downloadStates = if (state != null) mapOf(work.id to state) else emptyMap(),
            idOf = { it.id },
            isBundledOf = { it.isBundled },
        ).onDevice.isNotEmpty()
}
