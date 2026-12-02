# Foreground service declarations (Play Console → App content → Foreground service permissions)

Dost declares two foreground services. Both are started only by an explicit user action and both show an ongoing notification the user can use to stop them.

## 1. `PeopleAudioCallService` (`foregroundServiceType="microphone|camera"`)

| Play Console field | Answer |
| --- | --- |
| Foreground service types | Microphone, Camera |
| Feature | Real-time audio and video calls between People/Circle contacts (WebRTC). |
| User-initiated? | Yes. The user starts or answers a call. Camera and microphone permissions are requested at that moment (`PeopleCallActivity`). |
| Why it must keep running | Keeps an active call's audio and video going when the user switches apps or turns the screen off. It stops when the call ends. |
| Impact if deferred or interrupted | The call drops or goes silent mid-conversation. |
| Video | Record a short screen capture: start a call between two test accounts → press Home → the call notification stays and audio continues → hang up → the notification disappears. |

## 2. `FloatingChatService` (`foregroundServiceType="specialUse"`, subtype property in the manifest)

| Play Console field | Answer |
| --- | --- |
| Foreground service type | Special use |
| Feature | Optional floating chat bubble ("chat head") for an AI friend. It is drawn over other apps with `SYSTEM_ALERT_WINDOW`. |
| User-initiated? | Yes. The user turns on the bubble in the app and grants "Display over other apps". It never starts on its own after boot. |
| Why it must keep running | The overlay window only exists while the service runs. Android requires a foreground service so the visible bubble isn't killed while the user is in another app. |
| How the user stops it | Drag the bubble to the close target, or use the ongoing notification. The service also stops when overlay permission is revoked. |
| Why no other API fits | There's no `foregroundServiceType` for user-visible overlays. Notification bubbles (`BubbleMetadata`) need a conversation notification for an incoming message, which doesn't cover a user-opened persistent chat head. |
| Video | Turn on the bubble → open another app → tap the bubble to open the mini chat → send a message → drag the bubble to close → the notification disappears. |

If Play rejects the special-use declaration, the fallback is to hide the floating-bubble setting in the Play build. Calls are unaffected. **Do not remove the feature without the owner's decision.**
