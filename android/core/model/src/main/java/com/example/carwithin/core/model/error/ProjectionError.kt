package com.example.carwithin.core.model.error

/** Structured failures for orchestration code; user-facing text is carried in [message]. */
sealed class ProjectionError(message: String) : Exception(message) {
    class Transport(message: String) : ProjectionError(message)
    class Input(message: String) : ProjectionError(message)
    class Output(message: String) : ProjectionError(message)
    class Connection(message: String) : ProjectionError(message)
}
