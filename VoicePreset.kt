package com.example.incallvoicechanger.audio

enum class VoicePreset(
    val label: String,
    val subtitle: String,
    val defaultPitch: Float,
    val defaultEcho: Float,
    val robotModFreqHz: Float = 0f,
    val radioFilter: Boolean = false
) {
    NORMAL(
        label = "Normal",
        subtitle = "Clean passthrough",
        defaultPitch = 1.0f,
        defaultEcho = 0.0f
    ),
    DEEP(
        label = "Deep",
        subtitle = "Lower resonant tone",
        defaultPitch = 0.72f,
        defaultEcho = 0.05f
    ),
    CHIPMUNK(
        label = "High",
        subtitle = "Bright upward pitch",
        defaultPitch = 1.45f,
        defaultEcho = 0.0f
    ),
    ROBOT(
        label = "Robot",
        subtitle = "Ring-modulated metallic",
        defaultPitch = 0.92f,
        defaultEcho = 0.12f,
        robotModFreqHz = 55f
    ),
    CAVE(
        label = "Echo",
        subtitle = "Spacious delay tail",
        defaultPitch = 0.95f,
        defaultEcho = 0.48f
    ),
    RADIO(
        label = "Radio",
        subtitle = "Walkie-talkie bandpass",
        defaultPitch = 1.0f,
        defaultEcho = 0.08f,
        radioFilter = true
    )
}
