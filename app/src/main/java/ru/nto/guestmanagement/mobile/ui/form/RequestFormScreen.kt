package ru.nto.guestmanagement.mobile.ui.form

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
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
import ru.nto.guestmanagement.mobile.data.CreateRequestBody
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.toApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

private val dateFmt = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)
private val dateRegex = Regex("^\\d{2}\\.\\d{2}\\.\\d{4}$")
private val timeRegex = Regex("^\\d{2}:\\d{2}$")
private val phoneRegex = Regex("^\\+7\\d{10}$")

private class FormViewModel(private val container: AppContainer) : ViewModel() {
    var fullName by mutableStateOf("")
    var phone by mutableStateOf("")
    var organization by mutableStateOf("")
    var purpose by mutableStateOf("")
    var date by mutableStateOf("")
    var timeFrom by mutableStateOf("")
    var timeTo by mutableStateOf("")

    var loading by mutableStateOf(false)
    var attempted by mutableStateOf(false)
    var commonError by mutableStateOf<String?>(null)

    var clientErrors by mutableStateOf<Map<String, String>>(emptyMap())
    var serverErrors by mutableStateOf<Map<String, String>>(emptyMap())

    private val api = RequestsApi(container.httpClient)

    fun onFieldChange(field: String, value: String, msg: (Int) -> String) {
        when (field) {
            "fullName" -> fullName = value
            "phone" -> phone = value
            "organization" -> organization = value
            "purpose" -> purpose = value
            "date" -> date = value
            "timeFrom" -> timeFrom = value
            "timeTo" -> timeTo = value
        }
        // Ключи серверных ошибок — имена полей тела запроса. Правка времени начала/окончания
        // должна снимать ошибку validFrom/validTo, а правка даты их не сбрасывает (по ТЗ).
        val serverKey = when (field) {
            "timeFrom" -> "validFrom"
            "timeTo" -> "validTo"
            else -> field
        }
        serverErrors = serverErrors - serverKey
        commonError = null
        if (attempted) {
            clientErrors = validate(msg)
        }
    }

    private fun parseDate(): LocalDate? {
        if (!dateRegex.matches(date.trim())) return null
        return try { LocalDate.parse(date.trim(), dateFmt) } catch (_: Exception) { null }
    }

    private fun parseTime(value: String): LocalTime? {
        if (!timeRegex.matches(value.trim())) return null
        return try { LocalTime.parse(value.trim(), timeFmt) } catch (_: Exception) { null }
    }

    fun validate(msg: (Int) -> String): Map<String, String> {
        val errs = mutableMapOf<String, String>()
        val fn = fullName.trim()
        if (fn.length < 5 || fn.length > 150) errs["fullName"] = msg(R.string.form_error_full_name)
        val ph = phone.trim()
        if (!phoneRegex.matches(ph)) errs["phone"] = msg(R.string.form_error_phone)
        val org = organization.trim()
        if (org.length > 150) errs["organization"] = msg(R.string.form_error_organization)
        val pu = purpose.trim()
        if (pu.length < 5 || pu.length > 200) errs["purpose"] = msg(R.string.form_error_purpose)

        val d = parseDate()
        if (d == null) errs["date"] = msg(R.string.form_error_date)

        val tf = parseTime(timeFrom)
        if (tf == null) {
            errs["validFrom"] = msg(R.string.form_error_time_from_format)
        }

        val tt = parseTime(timeTo)
        if (tt == null) {
            errs["validTo"] = msg(R.string.form_error_time_to_format)
        }

        if (d != null && tf != null) {
            val fromDt = LocalDateTime.of(d, tf)
            if (fromDt.isBefore(container.timeProvider.now())) {
                errs["validFrom"] = msg(R.string.form_error_time_from_past)
            }
            if (tt != null) {
                val toDt = LocalDateTime.of(d, tt)
                if (!toDt.isAfter(fromDt)) {
                    errs["validTo"] = msg(R.string.form_error_time_to_order)
                }
            }
        } else if (tf != null && tt != null && !tt.isAfter(tf)) {
            // if date invalid, still can't fully check same-day order against fromDt; but format ok and order bad by time alone not enough if date missing.
            // spec: "окончание не позже начала / не в тот же день" - needs date context; skip when date invalid.
        }

        return errs
    }

    fun submit(onCreated: () -> Unit, onSessionExpired: () -> Unit, msg: (Int) -> String) {
        if (loading) return
        attempted = true
        commonError = null
        val errs = validate(msg)
        clientErrors = errs
        if (errs.isNotEmpty()) return

        val d = parseDate()!!
        val tf = parseTime(timeFrom)!!
        val tt = parseTime(timeTo)!!
        val fromDt = LocalDateTime.of(d, tf).withSecond(0).withNano(0)
        val toDt = LocalDateTime.of(d, tt).withSecond(0).withNano(0)
        val orgTrim = organization.trim()
        val body = CreateRequestBody(
            fullName = fullName.trim(),
            phone = phone.trim(),
            organization = if (orgTrim.isEmpty()) null else orgTrim,
            purpose = purpose.trim(),
            validFrom = fromDt.toApi(),
            validTo = toDt.toApi(),
        )

        loading = true
        viewModelScope.launch {
            val code = container.session.current() ?: run {
                loading = false
                onSessionExpired()
                return@launch
            }
            when (val res = api.create(code, body)) {
                is ApiResult.Success -> {
                    loading = false
                    onCreated()
                }
                is ApiResult.Unauthorized -> {
                    loading = false
                    container.session.clear()
                    onSessionExpired()
                }
                is ApiResult.FieldErrors -> {
                    loading = false
                    serverErrors = res.errors
                }
                is ApiResult.Conflict -> {
                    loading = false
                    commonError = msg(R.string.form_error_duplicate)
                }
                is ApiResult.Network, is ApiResult.Failure -> {
                    loading = false
                    commonError = msg(R.string.form_error_network)
                }
                else -> {
                    loading = false
                    commonError = msg(R.string.form_error_network)
                }
            }
        }
    }

    fun shownError(field: String): String? = clientErrors[field] ?: serverErrors[field]
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestFormScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreated: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: FormViewModel = containerViewModel { FormViewModel(container) }
    val sFullName = stringResource(R.string.form_error_full_name)
    val sPhone = stringResource(R.string.form_error_phone)
    val sOrg = stringResource(R.string.form_error_organization)
    val sPurpose = stringResource(R.string.form_error_purpose)
    val sDate = stringResource(R.string.form_error_date)
    val sTfFmt = stringResource(R.string.form_error_time_from_format)
    val sTfPast = stringResource(R.string.form_error_time_from_past)
    val sTtFmt = stringResource(R.string.form_error_time_to_format)
    val sTtOrder = stringResource(R.string.form_error_time_to_order)
    val sDup = stringResource(R.string.form_error_duplicate)
    val sNet = stringResource(R.string.form_error_network)

    fun m(id: Int): String = when (id) {
        R.string.form_error_full_name -> sFullName
        R.string.form_error_phone -> sPhone
        R.string.form_error_organization -> sOrg
        R.string.form_error_purpose -> sPurpose
        R.string.form_error_date -> sDate
        R.string.form_error_time_from_format -> sTfFmt
        R.string.form_error_time_from_past -> sTfPast
        R.string.form_error_time_to_format -> sTtFmt
        R.string.form_error_time_to_order -> sTtOrder
        R.string.form_error_duplicate -> sDup
        R.string.form_error_network -> sNet
        else -> ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.form_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.testTag(TestIds.FORM_BACK)) {
                        Text(stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            FormField(vm.fullName, { vm.onFieldChange("fullName", it, ::m) }, stringResource(R.string.form_full_name), TestIds.FORM_FULL_NAME, vm.shownError("fullName"), TestIds.FORM_ERROR_FULL_NAME)
            FormField(vm.phone, { vm.onFieldChange("phone", it, ::m) }, stringResource(R.string.form_phone), TestIds.FORM_PHONE, vm.shownError("phone"), TestIds.FORM_ERROR_PHONE)
            FormField(vm.organization, { vm.onFieldChange("organization", it, ::m) }, stringResource(R.string.form_organization), TestIds.FORM_ORGANIZATION, vm.shownError("organization"), TestIds.FORM_ERROR_ORGANIZATION)
            FormField(vm.purpose, { vm.onFieldChange("purpose", it, ::m) }, stringResource(R.string.form_purpose), TestIds.FORM_PURPOSE, vm.shownError("purpose"), TestIds.FORM_ERROR_PURPOSE)
            FormField(vm.date, { vm.onFieldChange("date", it, ::m) }, stringResource(R.string.form_date), TestIds.FORM_DATE, vm.shownError("date"), TestIds.FORM_ERROR_DATE)
            FormField(vm.timeFrom, { vm.onFieldChange("timeFrom", it, ::m) }, stringResource(R.string.form_time_from), TestIds.FORM_TIME_FROM, vm.shownError("validFrom"), TestIds.FORM_ERROR_VALID_FROM)
            FormField(vm.timeTo, { vm.onFieldChange("timeTo", it, ::m) }, stringResource(R.string.form_time_to), TestIds.FORM_TIME_TO, vm.shownError("validTo"), TestIds.FORM_ERROR_VALID_TO)

            val common = vm.commonError
            if (common != null) {
                Text(common, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(TestIds.FORM_ERROR_COMMON))
                Spacer(modifier = Modifier.height(8.dp))
            }

            Button(
                onClick = { vm.submit(onCreated, onSessionExpired, ::m) },
                enabled = !vm.loading,
                modifier = Modifier.fillMaxWidth().testTag(TestIds.FORM_SUBMIT)
            ) {
                Text(stringResource(R.string.form_submit))
            }
            if (vm.loading) {
                Spacer(modifier = Modifier.height(8.dp))
                CircularProgressIndicator(modifier = Modifier.size(32.dp).testTag(TestIds.FORM_LOADING))
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    fieldTag: String,
    error: String?,
    errorTag: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag(fieldTag)
    )
    if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(errorTag))
    }
    Spacer(modifier = Modifier.height(8.dp))
}
