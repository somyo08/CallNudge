# Security

Please report a security problem privately: on this repository's **Security** tab, choose **Report a vulnerability**. If that button is missing, open an issue that only asks for a private contact, without details.

Only the latest release gets fixes. This is a hobby project, so answers can take a while.

Known and accepted for now:
- The band's secure channel uses keys that are public in Fitbit's own open-source code. CallNudge relies on the Bluetooth pairing to know it is talking to your band.
- The native library contains Mbed TLS 2.28, which its makers no longer maintain.

Releases are signed. The certificate's SHA-256 fingerprint is in the [README](README.md#check-that-a-download-is-genuine).
