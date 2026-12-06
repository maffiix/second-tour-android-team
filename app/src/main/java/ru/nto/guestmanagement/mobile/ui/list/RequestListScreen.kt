package ru.nto.guestmanagement.mobile.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestSummary
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.formatDate
import ru.nto.guestmanagement.mobile.data.formatInterval
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

private data class Filter(val labelRes: Int, val tag: String, val status: RequestStatus?)

private val filters = listOf(
    Filter(R.string.filter_all, TestIds.REQUESTS_FILTER_ALL, null),
    Filter(R.string.filter_pending, TestIds.REQUESTS_FILTER_PENDING, RequestStatus.PENDING),
    Filter(R.string.filter_approved, TestIds.REQUESTS_FILTER_APPROVED, RequestStatus.APPROVED),
    Filter(R.string.filter_rejected, TestIds.REQUESTS_FILTER_REJECTED, RequestStatus.REJECTED),
    Filter(R.string.filter_cancelled, TestIds.REQUESTS_FILTER_CANCELLED, RequestStatus.CANCELLED),
)

private class ListViewModel(private val container: AppContainer) : ViewModel() {
    var items by mutableStateOf<List<RequestSummary>>(emptyList())
    var selectedFilter by mutableStateOf(filters[0])
    var hasLoaded by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var error by mutableStateOf(false)
    var offline by mutableStateOf(false)

    private val api = RequestsApi(container.httpClient)
    private val gate = RefreshGate()

    fun refresh(onSessionExpired: () -> Unit) {
        gate.launch(viewModelScope) {
            loading = true
            val code = container.session.current() ?: run {
                loading = false
                onSessionExpired()
                return@launch
            }
            when (val res = api.list(code, selectedFilter.status)) {
                is ApiResult.Success -> {
                    items = res.value
                    hasLoaded = true
                    error = false
                    offline = false
                }
                is ApiResult.Unauthorized -> {
                    container.session.clear()
                    onSessionExpired()
                }
                is ApiResult.Network, is ApiResult.Failure -> {
                    if (hasLoaded) {
                        offline = true
                    } else {
                        error = true
                    }
                }
                else -> {
                    if (hasLoaded) offline = true else error = true
                }
            }
            loading = false
        }
    }

    fun onFilter(f: Filter, onSessionExpired: () -> Unit) {
        if (selectedFilter == f) return
        selectedFilter = f
        gate.cancel()
        refresh(onSessionExpired)
    }

    fun logout(onLogout: () -> Unit) {
        viewModelScope.launch {
            container.session.clear()
            onLogout()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RequestListScreen(
    container: AppContainer,
    onOpenDetails: (Long) -> Unit,
    onAddRequest: () -> Unit,
    onLogout: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: ListViewModel = containerViewModel { ListViewModel(container) }

    ResumeEffect { vm.refresh(onSessionExpired) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.list_title)) },
                actions = {
                    TextButton(onClick = { vm.refresh(onSessionExpired) }, modifier = Modifier.testTag(TestIds.REQUESTS_REFRESH)) {
                        Text(stringResource(R.string.action_refresh))
                    }
                    TextButton(onClick = { vm.logout(onLogout) }, modifier = Modifier.testTag(TestIds.REQUESTS_LOGOUT)) {
                        Text(stringResource(R.string.action_logout))
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filters.forEach { f ->
                    FilterChip(
                        selected = vm.selectedFilter == f,
                        onClick = { vm.onFilter(f, onSessionExpired) },
                        label = { Text(stringResource(f.labelRes)) },
                        modifier = Modifier.testTag(f.tag)
                    )
                }
            }
            Button(
                onClick = onAddRequest,
                modifier = Modifier.fillMaxWidth().testTag(TestIds.REQUESTS_ADD)
            ) {
                Text(stringResource(R.string.action_add))
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (vm.offline) {
                Text(stringResource(R.string.offline), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(TestIds.REQUESTS_OFFLINE))
                Spacer(modifier = Modifier.height(8.dp))
            }
            if (vm.error && !vm.hasLoaded) {
                Text(stringResource(R.string.list_error), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(TestIds.REQUESTS_ERROR))
                Spacer(modifier = Modifier.height(8.dp))
            } else if (vm.hasLoaded && vm.items.isEmpty()) {
                Text(stringResource(R.string.list_empty), modifier = Modifier.testTag(TestIds.REQUESTS_EMPTY))
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(vm.items) { index, item ->
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag(TestIds.requestsPos(index))
                        ) {
                            // Клик — отдельный слой поверх содержимого, а не родитель текстов:
                            // Modifier.clickable объединяет семантику потомков и скрывает их testTag.
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(item.fullName, modifier = Modifier.weight(1f).testTag(TestIds.REQUEST_NAME), style = MaterialTheme.typography.titleMedium)
                                        StatusLabel(item.status, TestIds.REQUEST_STATUS)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(formatDate(item.validFrom), modifier = Modifier.testTag(TestIds.REQUEST_DATE))
                                    Text(formatInterval(item.validFrom, item.validTo), modifier = Modifier.testTag(TestIds.REQUEST_TIME))
                                }
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .clickable { onOpenDetails(item.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
