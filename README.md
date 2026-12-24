# InCall Voice Changer (Android Studio Starter Project)

A clean **Kotlin + Jetpack Compose** Android starter project with a real-time, zero-dependency PCM16 voice changer engine (`AudioRecord` -> `VoiceProcessor` -> `AudioTrack`) running inside a microphone Foreground Service.

## Important Android Platform Note
On standard **unrooted** Android devices (Android 9+), the operating system blocks third-party apps from directly modifying or injecting audio into **cellular (SIM/GSM/VoLTE/5G) call uplink streams**.

This project gives you the real-time DSP engine and UI so you can:
1. **Monitor & tune voice presets live** using wired/Bluetooth headphones.
2. **Integrate `VoiceProcessor` directly into your own VoIP calling app** (WebRTC, SIP, Agora, LiveKit, etc.), where your app controls the microphone stream before sending it over the network.
3. **Use acoustic loopback / external USB audio routing** for compatible call setups.

## Included Features
- **6 Voice Presets**: Normal, Deep, High, Robot (ring modulation), Echo (feedback delay), and Radio (bandpass + soft clipping).
- **Live Controls**: Real-time Pitch Shift (50%–200%) and Echo Mix (0%–75%) sliders.
- **Foreground Service**: Keeps audio processing alive when switching apps (`foregroundServiceType="microphone"`).
- **Runtime Permissions**: Requests `RECORD_AUDIO` and `POST_NOTIFICATIONS` (Android 13+).

## How to Open & Run
1. Unzip `InCallVoiceChanger.zip`.
2. Open **Android Studio** (Koala / Ladybug or newer) and select **Open** -> choose the `InCallVoiceChanger` folder.
3. Wait for Gradle Sync to download dependencies (Android SDK 34 required).
4. Connect a real Android device (emulators often have high audio latency/feedback), plug in headphones to avoid microphone feedback, and click **Run**.

## Upgrading for Production VoIP Quality
`VoiceProcessor.kt` uses pure Kotlin so it builds instantly without NDK setup. For lower latency and studio-grade formant preservation, replace the pitch-shifting stage with:
- **Google Oboe** (C++ low-latency audio I/O)
- **SoundTouch** or **Signalsmith Stretch** (C++ pitch/formant shifting)
- **WebRTC Android SDK** (if adding built-in internet calling)
