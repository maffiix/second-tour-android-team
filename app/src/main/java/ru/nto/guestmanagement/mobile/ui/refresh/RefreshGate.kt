package ru.nto.guestmanagement.mobile.ui.refresh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class RefreshGate {
    private var job: Job? = null

    fun launch(scope: CoroutineScope, block: suspend () -> Unit): Job? {
        if (job?.isActive == true) return null
        val newJob = scope.launch { block() }
        job = newJob
        newJob.invokeOnCompletion {
            if (job === newJob) job = null
        }
        return newJob
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}
