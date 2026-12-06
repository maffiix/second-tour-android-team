package ru.nto.guestmanagement.mobile.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel

private class LoginViewModel(private val container: AppContainer) : ViewModel() {
    var code by mutableStateOf("")
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var checkedSaved by mutableStateOf(false)

    private val api = RequestsApi(container.httpClient)
    private val codeRegex = Regex("^[A-Za-z0-9]{4}$")

    fun isValid(): Boolean = codeRegex.matches(code)

    fun checkSaved(onLoggedIn: () -> Unit) {
        if (checkedSaved) return
        checkedSaved = true
        viewModelScope.launch {
            val saved = container.session.current()
            if (!saved.isNullOrEmpty()) {
                onLoggedIn()
            }
        }
    }

    fun onCodeChange(value: String) {
        code = value
        error = null
    }

    fun submit(onLoggedIn: () -> Unit, defaultError: String) {
        if (!isValid() || loading) return
        loading = true
        error = null
        val entered = code
        viewModelScope.launch {
            when (api.auth(entered)) {
                is ApiResult.Success -> {
                    container.session.save(entered)
                    loading = false
                    onLoggedIn()
                }
                is ApiResult.Unauthorized -> {
                    loading = false
                    error = defaultError
                }
                is ApiResult.Network, is ApiResult.Failure -> {
                    loading = false
                    error = defaultError
                }
                else -> {
                    loading = false
                    error = defaultError
                }
            }
        }
    }
}

@Composable
fun LoginScreen(container: AppContainer, sessionExpired: Boolean, onLoggedIn: () -> Unit) {
    val vm: LoginViewModel = containerViewModel { LoginViewModel(container) }
    val defaultError = stringResource(R.string.login_error_other)

    LaunchedEffect(Unit) {
        vm.checkSaved(onLoggedIn)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = stringResource(R.string.login_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(24.dp))
        OutlinedTextField(
            value = vm.code,
            onValueChange = vm::onCodeChange,
            label = { Text(stringResource(R.string.login_code_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag(TestIds.AUTH_CODE)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { vm.submit(onLoggedIn, defaultError) },
            enabled = vm.isValid() && !vm.loading,
            modifier = Modifier.fillMaxWidth().testTag(TestIds.AUTH_SUBMIT)
        ) {
            Text(stringResource(R.string.login_submit))
        }
        if (vm.loading) {
            Spacer(modifier = Modifier.height(16.dp))
            CircularProgressIndicator(modifier = Modifier.size(32.dp).testTag(TestIds.AUTH_LOADING))
        }
        val err = vm.error
        if (err != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = err,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(TestIds.AUTH_ERROR)
            )
        }
        if (sessionExpired) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.login_session_expired),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(TestIds.AUTH_SESSION_EXPIRED)
            )
        }
    }
}
