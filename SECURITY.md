# Security Policy

## Reporting a vulnerability

Please **do not open a public issue** for security problems.

Use GitHub's private reporting instead: go to the **Security** tab of this repository and click **Report a vulnerability**. The report is visible only to the maintainer.

This is a hobby project maintained in spare time: reports are welcome and will be looked at, but there is no guaranteed response time.

## Supported versions

Only the latest release receives fixes.

## Automated checks

- **CodeQL** analyzes the source code on every change and once a week.
- **Dependabot** alerts are enabled for known vulnerabilities in the libraries the app uses.
- **Secret scanning** with push protection prevents credentials from being committed.

## Known, intentional behavior

These are design choices for an app that talks to servers on your home network. Automated scanners may flag them.

- **Plain HTTP is allowed.** Most self-hosted services on a home network run without HTTPS, so the app permits unencrypted connections. Use HTTPS or a VPN if your services are reachable from outside your home.
- **"Ignore self-signed certificate" option.** Off by default and set per service. When you turn it on for a service, the app accepts any certificate from that server, which is needed for self-signed certificates but removes protection against man-in-the-middle attacks. Only use it on networks you trust.
- **No certificate pinning.** Pinning means accepting only one specific, known certificate. It isn't possible for an app that connects to self-hosted servers whose certificates differ for every user, so the app relies on the system and user-installed certificate authorities instead (CodeQL rule `java/android/missing-certificate-pinning`).
- **The fingerprint lock is a screen lock, not encryption.** "Fingerprint unlock" hides the app behind the system biometric prompt, but it is not tied to a cryptographic key. Your credentials are already encrypted separately with the Android Keystore; on a rooted device, someone with physical access could bypass the lock screen itself (CodeQL rule `java/android/insecure-local-authentication`).
- **User-installed certificates are trusted**, so you can add your own certificate authority on the phone instead of using the option above.
- **Exported configuration files contain API keys in plain text.** A note next to the export button says so; keep the file safe.

## What the app does with your data

- Credentials are stored on the device, encrypted with the Android Keystore.
- The app connects only to the servers you configure. The only external service it contacts is TMDB's image server (`image.tmdb.org`), to load posters for titles shown by Seerr. Trailers open in YouTube or your browser.
- To open faster, the app keeps a copy of the last library lists (titles, paths, file details) in its private cache folder on the phone. No credentials are stored there; it is deleted when you remove a service or import a configuration, and Android can clear it at any time.
- There are no analytics, ads or trackers.
