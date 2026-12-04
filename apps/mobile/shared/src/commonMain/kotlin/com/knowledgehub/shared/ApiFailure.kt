package com.knowledgehub.shared

sealed class ApiFailure(message: String) : Exception(message) {
    class Http(val status: Int, val code: String?, message: String) : ApiFailure(message)
    class Timeout : ApiFailure("The request timed out.")
    class Network : ApiFailure("Could not reach the server.")
    class InvalidResponse : ApiFailure("The server returned an unexpected response.")
    class SessionStorage : ApiFailure("Secure session storage is unavailable.")
    class SessionRefreshRequired : ApiFailure("Restore your session before making changes.")
}
