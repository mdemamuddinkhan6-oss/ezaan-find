# EZAAN Find (`com.ezaan.find`)

Consent-based family safety & location sharing Android app built with Kotlin, Jetpack Compose, Material 3, Firebase Authentication, and Cloud Firestore.

## Features

- **Email/Password Authentication (Primary)**
  - Sign up with Real Name, Mobile Number, Email, unique User ID (`3–30` lowercase chars), and Password.
  - Login with **Email OR User ID** + Password (resolves `userIds/{userId} -> {email, uid}` before calling Firebase Auth).
  - Forgot Password sends a real Firebase password reset email.
  - **Passwords are never stored in Firestore.**
- **Explicit Consent Screen (Hindi + English)**
  - Shown before sharing starts: clearly explains that live location, battery, mobile number, and name are visible to the admin (`mdemamuddinkhan6@gmail.com`).
  - `Agree / सहमत हूँ` or `Not now / अभी नहीं`, plus instant **Pause / रोकें** that clears coordinates (`0, 0`).
- **Permissions Checklist (One line each)**
  - Fine + Coarse Location (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`)
  - Background Location — *"Allow all the time"* (`ACCESS_BACKGROUND_LOCATION`)
  - Notifications (`POST_NOTIFICATIONS`, Android 13+)
  - Battery Optimization Exemption (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
  - Do Not Disturb Access — *Optional* (`ACCESS_NOTIFICATION_POLICY`)
- **Foreground Tracking Service (`EzaanTrackingService`)**
  - Visible ongoing notification with quick **Pause / रोकें** action.
  - Writes exact fields to `users/{uid}`: `name`, `userId`, `mobile`, `email`, `lat`, `lng`, `accuracy`, `updatedAt`, `battery`, `charging`, `online`, `lastSeen`, `deviceModel`, `sharing`, `consent`, `ringStatus`, and `ringCommand`.
- **Loud Ring Listener**
  - Listens on `users/{uid}.ringCommand`.
  - Raises `STREAM_ALARM` to maximum volume, loops alarm + vibration, updates `ringStatus = "ringing"`, and shows a full-screen **Stop Ring / रिंग बंद करें** overlay (restoring previous alarm volume when stopped).
- **Verified Admin Panel**
  - Visible only to `mdemamuddinkhan6@gmail.com`.
  - Enforced server-side in `firestore.rules` with `request.auth.token.email_verified == true`.
  - Reads all users and can update only `ringCommand` (`"ring"` / `"stop"`).

## Required Firebase Console Setup

1. Open **Firebase Console → Authentication → Sign-in method**.
2. Enable **Email/Password**.
3. Sign in with `mdemamuddinkhan6@gmail.com` and verify the email address (tap **Send Verification Email** in Settings/Admin tab) so `firestore.rules` grants verified admin access.
4. Deploy `firestore.rules` to database `ai-studio-android-ezaanfin-89f482e2-2b65-4382-a992-76929b75569d`.

## Important Limitations (Honest Notes)

- **SMS OTP requires Firebase Blaze (pay-as-you-go) billing**: Phone/SMS OTP verification is intentionally **not faked** in this app.
- **Phone Switched Off / No Network**: When a device is powered off, out of battery, or offline, live location and remote ring commands cannot reach it. Only the **last uploaded location** and `lastSeen` timestamp are available.
- **Android Battery & OEM Restrictions**: Some Android manufacturers restrict background services unless battery optimization is exempted and "Allow all the time" location is granted.
- **App Security**: Firestore rules restrict `users/{uid}` to the owning user or verified admin (`mdemamuddinkhan6@gmail.com`), and `userIds/{userId}` allows single-doc lookup only (no list scraping, no passwords).

## Firestore Security Rules Verification

```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```
