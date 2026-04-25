package com.example.inventoryapp.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.inventoryapp.repository.UserRepository

/**
 * ViewModel for the login screen.
 *
 * Encapsulates the validation rules ("username and password must be
 * non-empty", "password must be at least 4 characters on signup")
 * and the auth/signup calls. The Activity is reduced to wiring
 * EditText changes into [login] / [createAccount] and observing
 * [authResult] and [statusMessage].
 */
class LoginViewModel(
    private val userRepo: UserRepository
) : ViewModel() {

    enum class AuthResult { SUCCESS, INVALID_CREDENTIALS, USERNAME_TAKEN, ACCOUNT_CREATED, NONE }

    private val _authResult = MutableLiveData<AuthResult>(AuthResult.NONE)
    val authResult: LiveData<AuthResult> = _authResult

    private val _statusMessage = MutableLiveData<String?>()
    val statusMessage: LiveData<String?> = _statusMessage

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) {
            _statusMessage.postValue("Please enter both username and password")
            return
        }
        userRepo.authenticate(username.trim(), password) { user ->
            if (user != null) {
                _authResult.postValue(AuthResult.SUCCESS)
            } else {
                _authResult.postValue(AuthResult.INVALID_CREDENTIALS)
                _statusMessage.postValue("Invalid username or password")
            }
        }
    }

    fun createAccount(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) {
            _statusMessage.postValue("Please enter both username and password")
            return
        }
        if (password.length < 4) {
            _statusMessage.postValue("Password must be at least 4 characters")
            return
        }
        userRepo.createAccount(username.trim(), password) { created ->
            if (created) {
                _authResult.postValue(AuthResult.ACCOUNT_CREATED)
                _statusMessage.postValue("Account created. You can now log in.")
            } else {
                _authResult.postValue(AuthResult.USERNAME_TAKEN)
                _statusMessage.postValue("Username already exists. Choose another.")
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.postValue(null)
    }

    fun resetAuthResult() {
        _authResult.postValue(AuthResult.NONE)
    }

    class Factory(
        private val userRepo: UserRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(LoginViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return LoginViewModel(userRepo) as T
        }
    }
}
