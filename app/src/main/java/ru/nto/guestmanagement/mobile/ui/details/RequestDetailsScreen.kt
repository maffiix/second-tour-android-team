package ru.nto.guestmanagement.mobile.ui.details

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestDetails
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.formatDateTime
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

private class DetailsViewModel(private val container: AppContainer, private val requestId: Long) : ViewModel() {
    var details by mutableStateOf<RequestDetails?>(null)
    var loading by mutableStateOf(false)
    var initialError by mutableStateOf(false)
    var offline by mutableStateOf(false)
    var cancelError by mutableStateOf<String?>(null)
    var showConfirm by mutableStateOf(false)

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
            when (val res = api.get(code, requestId)) {
                is ApiResult.Success -> {
                    details = res.value
                    initialError = false
                    offline = false
                }
                is ApiResult.Unauthorized -> {
                    container.session.clear()
                    onSessionExpired()
                }
                is ApiResult.NotFound, is ApiResult.Network, is ApiResult.Failure, is ApiResult.Conflict, is ApiResult.FieldErrors -> {
                    if (details != null) {
                        offline = true
                    } else {
                        initialError = true
                    }
                }
            }
            loading = false
        }
    }

    fun cancel(onSessionExpired: () -> Unit, conflictMsg: String, networkMsg: String) {
        showConfirm = false
        viewModelScope.launch {
            val code = container.session.current() ?: run {
                onSessionExpired()
                return@launch
            }
            when (val res = api.cancel(code, requestId)) {
                is ApiResult.Success -> {
                    details = res.value
                    cancelError = null
                    initialError = false
                    offline = false
                }
                is ApiResult.Unauthorized -> {
                    container.session.clear()
                    onSessionExpired()
                }
                is ApiResult.Conflict -> {
                    cancelError = conflictMsg
                    reloadAfterConflict(onSessionExpired)
                }
                is ApiResult.Network, is ApiResult.Failure -> {
                    cancelError = networkMsg
                }
                else -> {
                    cancelError = networkMsg
                }
            }
        }
    }

    private fun reloadAfterConflict(onSessionExpired: () -> Unit) {
        viewModelScope.launch {
            val code = container.session.current() ?: run {
                onSessionExpired()
                return@launch
            }
            when (val res = api.get(code, requestId)) {
                is ApiResult.Success -> {
                    details = res.value
                    initialError = false
                    offline = false
                }
                is ApiResult.Unauthorized -> {
                    container.session.clear()
                    onSessionExpired()
                }
                else -> {}
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestDetailsScreen(
    container: AppContainer,
    requestId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: DetailsViewModel = containerViewModel { DetailsViewModel(container, requestId) }
    val conflictMsg = stringResource(R.string.details_cancel_conflict)
    val networkMsg = stringResource(R.string.details_cancel_network)

    ResumeEffect { vm.refresh(onSessionExpired) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.details_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.testTag(TestIds.DETAILS_BACK)) {
                        Text(stringResource(R.string.action_back))
                    }
                },
                actions = {
                    TextButton(onClick = { vm.refresh(onSessionExpired) }, modifier = Modifier.testTag(TestIds.DETAILS_REFRESH)) {
                        Text(stringResource(R.string.action_refresh))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            val d = vm.details
            if (vm.offline) {
                Text(stringResource(R.string.offline), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(TestIds.DETAILS_OFFLINE))
                Spacer(modifier = Modifier.height(8.dp))
            }
            if (vm.initialError && d == null) {
                Text(stringResource(R.string.details_error), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(TestIds.DETAILS_ERROR))
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = { vm.refresh(onSessionExpired) }, modifier = Modifier.testTag(TestIds.DETAILS_RETRY)) {
                    Text(stringResource(R.string.action_retry))
                }
            } else if (d != null) {
                DetailRow(stringResource(R.string.details_label_id), d.id.toString(), TestIds.DETAILS_ID)
                DetailRow(stringResource(R.string.details_label_name), d.fullName, TestIds.DETAILS_NAME)
                DetailRow(stringResource(R.string.details_label_phone), d.phone, TestIds.DETAILS_PHONE)
                if (!d.organization.isNullOrEmpty()) {
                    DetailRow(stringResource(R.string.details_label_organization), d.organization, TestIds.DETAILS_ORGANIZATION)
                }
                DetailRow(stringResource(R.string.details_label_purpose), d.purpose, TestIds.DETAILS_PURPOSE)
                DetailRow(stringResource(R.string.details_label_from), formatDateTime(d.validFrom), TestIds.DETAILS_VALID_FROM)
                DetailRow(stringResource(R.string.details_label_to), formatDateTime(d.validTo), TestIds.DETAILS_VALID_TO)
                Text(stringResource(R.string.details_label_status), style = MaterialTheme.typography.labelSmall)
                StatusLabel(d.status, TestIds.DETAILS_STATUS)
                Spacer(modifier = Modifier.height(8.dp))
                DetailRow(stringResource(R.string.details_label_created), formatDateTime(d.createdAt), TestIds.DETAILS_CREATED_AT)
                DetailRow(stringResource(R.string.details_label_updated), formatDateTime(d.updatedAt), TestIds.DETAILS_UPDATED_AT)
                if (d.status == RequestStatus.REJECTED && d.comment != null) {
                    DetailRow(stringResource(R.string.details_label_comment), d.comment, TestIds.DETAILS_COMMENT)
                }

                val cancelErr = vm.cancelError
                if (cancelErr != null) {
                    Text(cancelErr, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_ERROR))
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (d.status == RequestStatus.PENDING) {
                    Button(onClick = { vm.showConfirm = true }, modifier = Modifier.fillMaxWidth().testTag(TestIds.DETAILS_CANCEL)) {
                        Text(stringResource(R.string.details_cancel))
                    }
                }
            }
        }
    }

    if (vm.showConfirm) {
        AlertDialog(
            onDismissRequest = { vm.showConfirm = false },
            title = { Text(stringResource(R.string.details_cancel_title)) },
            text = { Text(stringResource(R.string.details_cancel_text)) },
            confirmButton = {
                TextButton(
                    onClick = { vm.cancel(onSessionExpired, conflictMsg, networkMsg) },
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_CONFIRM)
                ) { Text(stringResource(R.string.details_cancel)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { vm.showConfirm = false },
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_DISMISS)
                ) { Text(stringResource(R.string.action_back)) }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String, tag: String) {
    Text(label, style = MaterialTheme.typography.labelSmall)
    Text(value, modifier = Modifier.testTag(tag))
    Spacer(modifier = Modifier.height(8.dp))
}
