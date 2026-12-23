# Theft Alert (Android)

Warns you about phishing links in WhatsApp, SMS and email **before you tap them**, from saved contacts and strangers alike.

## How it works

1. Android passes each new notification to Theft Alert (WhatsApp, WhatsApp Business, Google/Samsung Messages, Gmail, Outlook, Samsung Email, Yahoo Mail, Telegram).
2. **No link in the message? It's thrown away immediately.** If there is a link, only the link is kept. The rest of the message is never stored or sent anywhere.
3. Each link is checked in this order:
   - **Our own database.** Links you reported, plus links the community confirmed. Instant, works offline.
   - **Google Safe Browsing.** Known phishing and malware sites.
   - **Links you marked as safe.**
   - **On-device red flags.** Fake bank or brand names (e.g. `sbi-kyc-update.top`), raw IP addresses, look-alike letters, `@` tricks, scam-prone domain endings, link shorteners.
4. If a link is risky, a heads-up alert pops over the chat with **Report as phishing** and **It's safe** buttons.

### Reporting ("add it to our database")
- When you tap **Report as phishing**, the link (and its whole website, unless it's a shared host like Google Drive) is **blocked on your phone right away.** Any later message with it gets flagged instantly.
- The report is also sent to the community server (`/server`). Once **3 different users** report the same link or site, it's pushed to every Theft Alert phone at the next sync. Requiring several users stops one person from blocking a legitimate site. Big well-known websites can never be blocked as a whole, and each install can send at most 50 reports a day.
- Only the link and a random install ID are sent. No phone number, no contacts, no messages.

You can also check any link by hand: open the app and paste it, or **Share** a link from any app to Theft Alert.

## Getting the APK

This workspace couldn't reach Android's download servers, so the APK isn't prebuilt. Two easy ways to get it:

**A. GitHub, no Android Studio needed**
1. Create a new GitHub repository and upload this whole folder (including `.github/`).
2. Open the **Actions** tab. "Build APK" runs automatically (about 5 minutes).
3. Open the finished run and download **TheftAlert-apk** under *Artifacts*. Unzip it to get `app-release.apk`.

**B. Android Studio**
Open this folder, wait for Gradle sync, then **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.

### Installing
Copy the APK to the phone, open it, and allow "Install unknown apps" when asked. Open Theft Alert, tap **Turn on protection**, and switch Theft Alert on in *Notification access*. Allow notifications when asked.

The APK is signed with a debug key, which is fine for testing. Before publishing on the Play Store, sign it with your own release key.

## Optional settings

Put these in `local.properties` (Android Studio) or as GitHub repository **Secrets** (Actions):

```
SAFE_BROWSING_API_KEY=your-google-api-key
COMMUNITY_API_URL=https://your-report-server.example.com
```

- **SAFE_BROWSING_API_KEY:** create one in Google Cloud Console and enable the "Safe Browsing API". Without it, the app still uses your reports, community reports and on-device red flags. Safe Browsing v4 is for non-commercial use. For a paid app, switch `SafeBrowsingClient.kt` to Google's **Web Risk API**.
- **COMMUNITY_API_URL:** where you run `server/server.py`. Without it, reports stay on that phone only.

## Running the community server

```
cd server
python3 server.py        # Python 3 standard library only, stores data in reports.db
```
Environment options: `PORT` (8080), `DB_PATH`, `CONFIRM_THRESHOLD` (3), `DAILY_LIMIT` (50). Host it behind HTTPS (Cloud Run, Render, Fly.io, or a VPS with nginx + Let's Encrypt).

## Limits to know
- Android only shows what's in the notification. Very long messages can be cut off, and muted chats may post no notification. Use **Share to Theft Alert** for those.
- Theft Alert can't stop the tap inside WhatsApp itself. It warns the moment the message arrives, which is normally before you open it.
- Google Play reviews apps that use notification access. Explain the "links only" privacy design in your Play listing and privacy policy.
- iOS can't do this (no access to WhatsApp or other apps' notifications). An iPhone version would be a share-sheet / paste-a-link checker.

## Project layout
```
app/src/main/java/com/theftalert/core/   pure Kotlin: link finder, URL tools, red-flag checks (unit-tested)
app/src/main/java/com/theftalert/app/    Android: notification listener, alerts, local database, Safe Browsing, community sync, main screen
app/src/test/                            unit tests (run automatically by the GitHub build)
server/server.py                         community report server
.github/workflows/build-apk.yml          builds the APK on GitHub
```
