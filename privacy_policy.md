# Monadic DNA Explorer - Privacy Policy
**Effective Date:** December 2, 2026
**Version:** 3.1

---

## 1. Overview

Monadic DNA Explorer is operated by **Recherché Inc.** (“we,” “us,” or “our”).  
We are committed to protecting your privacy and limiting data collection to the minimum necessary to operate this research tool.

We do not sell or rent genetic data, or intentionally use genotype values or individual variant results for our own marketing or research. Raw genotype files are processed on the device as part of import and are not uploaded by that import action. AI features send relevant results and other prompt content to the selected AI provider; native apps ask for AI-sharing confirmation first. Study retrieval also sends text to the configured Explorer backend, and optional native sync sends encrypted vault records to Apple or Google services; see below.

The web app may use an optional account for paid features. Native apps do not require a Monadic DNA account: purchases use the Apple App Store or Google Play account, and optional sync uses the associated iCloud or Google account.

---

## 2. Data We Process

### 2.1 Genetic Data
- The genotype file you select is parsed and matched **locally** in the browser or native app; importing it does not upload the raw file. You may separately paste or attach sensitive data in Chat, which can then be sent as described in Sections 2.5 and 4.1.
- The web app keeps imported DNA/results in memory unless you choose to save them. Android and iOS save genotype calls, study matches and customization in an encrypted on-device vault after device authentication.
- Optional native sync sends app-encrypted vault records to the private iCloud database (iOS) or Google Drive app-data area (Android). A separate sync key is stored using iCloud Keychain or Google Play services Block Store, subject to the device and account conditions in Section 2.2. Apple and Google handle account access and their respective cloud services. This is separate from direct AI-provider and Explorer-backend requests.

### 2.2 Saving, Recovery and Optional Encrypted Sync
The web app's **Save** controls encrypt data using AES-256-GCM and a PBKDF2-derived passphrase key in IndexedDB. Native apps encrypt data using a random data key wrapped by a device-authenticated Secure Enclave key on iOS or Android Keystore key (StrongBox preferred) on Android. Android hardware backing depends on the device. Local native data is excluded from operating-system backups. Device wrapping keys do not sync.

Native sync uses a separate key, not the device's wrapping key. On iOS the app stores it in a synchronizable iCloud Keychain item. On Android the app enables Block Store cloud backup only when Google reports that end-to-end encryption is available. Key backup and restoration depend on platform support, account and device settings; a new device may not be able to restore the data. Native portable recovery-passphrase backups are not offered. We cannot recover a lost web passphrase or device key.

Native sync is **opt-in** and uses your own iCloud or Google account; it does not create an account with Recherché Inc. Records are encrypted by the app before upload. Sync is currently between devices on the same platform, not between iOS, Android and web. The platform provider handles authentication, cloud storage, and service metadata, and its own privacy and retention policies apply. The apps merge customization fields and select the newest genotype import when resolving sync state; they do not offer a manual conflict-resolution screen.

Deleting local data does not by itself delete the cloud copy, data on another device, or exported files. Turning sync off on a device with sync enabled requests deletion of the app's live cloud records and reports success after that deletion operation succeeds. Removal of the sync key is best-effort and can fail without a separate error. Provider backups, key copies and data on other devices may remain; another device still syncing may recreate cloud records. Manage sync and local copies on each device, and delete exports separately.

You may also export your results to a file on your device. The app does not encrypt exported files; device or storage-provider protections may still apply. You are responsible for their secure handling. We recommend:
- Storing exported files on encrypted storage
- Deleting exported files when no longer needed
- Avoiding upload to cloud services or unsecured locations

### 2.3 Personalization Data
You may optionally enter details such as age, sex at birth, ancestry, health conditions, family history, medications, smoking, alcohol use, and diet to make AI interpretations more relevant. Saved personalization is encrypted on your device and, on native apps if you enable sync, included in the encrypted platform-cloud records described in Section 2.2. AI requests may include relevant profile details. When enabled in the native apps, Apple Health or Health Connect summaries may also be included; the app can include recent blood-pressure or weight values as well as averages.

### 2.4 Account and Payment Data
The web app's optional account and payment flows use **Dynamic**, **Stripe**, and supported public blockchains; those providers process account/payment information under their own terms. If you connect X through **ReplyCorp** for a discount, the web app shares purchase information as described below.

Native subscriptions and report passes are purchased through the Apple App Store or Google Play and are tied to the store account on the device. The app receives transaction or purchase identifiers and entitlement status needed to provide and restore purchases. Apple and Google process payment details; Recherché Inc. does not receive your full card information through these native billing flows. Native sync uses platform accounts but is not a Monadic DNA sign-in.

Stablecoin transactions on a public blockchain, including wallet address and payment amount, are visible to anyone and cannot be deleted. The web app checks payment status using a blockchain data provider (Alchemy).

Store payment details are separate from native vault sync. If you enable iCloud sync on iOS, the app includes a report-pass ledger in its encrypted sync records. The ledger contains App Store transaction IDs, report-pass types, and records of pass use so the app can track which passes are available across your synced iOS devices.

### 2.5 Search and Chat Text
- Study search sends search text to the configured Explorer backend, including for semantic retrieval. In native Chat, the first question can include a portion of each attached text document in this retrieval request; Research sends generated search terms to the backend. A question, attachment or generated term can itself contain genetic or health information. Study search is a separate data flow from sending prompts to an AI provider.
- The backend creates embeddings and its implementation can cache normalized query text in process memory. Some study-search parameters can also appear in backend logs, and requests may appear in infrastructure logs. We have not verified hosting and infrastructure logging, backup or retention practices; do not enter sensitive text into search unless you are comfortable with that processing.
- Imported genotype files and the full local database are not sent to the Explorer backend as part of import or study retrieval. AI requests send matched results and prompt content directly to your selected AI provider as described in Section 4.1. Native apps may also save the most recent conversation and report in the encrypted local vault.

### 2.6 Web Analytics and Advertising Data
The web app uses **Google Analytics** to understand overall usage patterns and improve the Service. Analytics data includes:
- Browser and OS type
- Device category
- Approximate location (city-level)
- Pages visited and feature usage, such as a DNA file being imported, analysis or report generation, and counts of variants, matches, results or conditions; error events may include truncated error messages

The web app also uses advertising measurement tools to understand which of our ads lead people to the Service:
- **Google Ads** conversion tracking
- The **Reddit** and **X (Twitter)** advertising pixels, along with their server-side conversion APIs when configured. These can receive page visits and events such as sign-ins, purchases, searches and DNA-file imports, as well as identifiers such as IP address and, for some events, browser user agent, which those platforms may use to match events to ad clicks.

Google Analytics is configured with IP anonymization. You can limit analytics and advertising tracking using your browser's privacy settings, a content blocker, or the [Google Analytics Opt-Out Add-on](https://tools.google.com/dlpage/gaoptout).

These events can reveal that you used DNA-related features and can include counts, even though the app's event payloads are not intended to include genotype values, individual matched variants, report contents or personalization details. Error messages, URLs and provider-side processing may also reveal information; avoid putting sensitive information in URLs.

### 2.7 Data Stored in Your Browser
The web app stores non-genetic settings in your browser's local storage: theme and AI provider settings, onboarding and terms acceptance flags, a public GWAS Catalog cache, promo and subscription status, and, if you connected X, your X user ID and handle. An AI provider API key entered on web is stored in that browser. Native apps store provider settings and credentials using device-local storage/keychain facilities.


---

## 3. Purpose of Data Processing

We use the data described above only to:
- Operate and improve the Service,
- Match your variants with published research,
- Process payments and confirm access to paid features,
- Measure usage and the effectiveness of our advertising.

We do **not** intentionally use genotype values or individual variant results for marketing, profiling, external research, or commercial resale. Web analytics and advertising events can nonetheless reveal use of DNA-related features and include counts, as described in Section 2.6.

---

## 4. Third-Party Services

### 4.1 AI Providers
When you use Chat, Research, commentary or reports, AI requests can include matched SNP identifiers, genotypes and risk information; your question and conversation history; relevant profile details; optional Health summaries; and text or images you attach. Native apps require AI-sharing confirmation before these requests; changing provider, model, credentials, backend, Ollama destination, or Health sharing clears that confirmation and cancels pending work where possible. Web AI features do not use the same native confirmation control. Revocation cannot recall information already sent.

- **nilAI (default):** AI prompts are sent directly from the app to nilAI. If you use nilAI access provided by Explorer, the app separately requests an access token from the Explorer backend. Native apps send a fresh public key with that request. The token request does not include the AI prompt. The app code does not establish provider-side retention, deletion, or protected-execution guarantees; consult the provider's current terms and privacy materials.
- **Ollama:** Requests go to the server address you configure. A remote server operator may access request contents. The current client constructs an HTTP endpoint, so remote use may also expose contents in transit on an untrusted network.
- **Hugging Face:** Requests are sent to Hugging Face using your configured API key and model identifier. The app's core appends `:together` to non-custom model identifiers without an explicit suffix. [Hugging Face states](https://huggingface.co/docs/inference-providers/security) that it does not store routed request bodies or responses; downstream providers have their own policies. [Together's zero data retention](https://docs.together.ai/docs/zero-data-retention) depends on account settings and configuration; retention for the actual routed configuration has not been verified.

Provider retention, training, review, subprocessors, and deletion practices can change and are not independently verified here. Do not share information with a provider unless you accept its current terms.

### 4.2 Other Services
- **Apple iCloud/CloudKit and iCloud Keychain** store iOS sync records and, when available, sync key material when you enable sync.
- **Google Drive and Google Play services Block Store** store Android sync records and, when supported, the sync key backup.
- **Explorer backend and embedding service** receive study-search text and generated research terms as described in Section 2.5. The Explorer backend also handles nilAI access-token requests as described in Section 4.1.
- **Dynamic** provides sign-in. See Dynamic's privacy policy.
- **Stripe** processes card payments. See [Stripe's Privacy Policy](https://stripe.com/privacy).
- **Apple App Store and Google Play** process native app purchases and provide purchase/entitlement information to the app.
- **Alchemy** provides blockchain data for checking stablecoin payments.
- **ReplyCorp** receives purchase information if you connect your X account (Section 2.4).
- **Google Analytics and Google Ads** operate under Google's [Privacy Policy](https://policies.google.com/privacy).
- **Reddit** and **X** advertising tools operate under those companies' privacy policies.
- **Europe PMC** is queried for public study abstracts using public study identifiers and may receive connection metadata.

---

## 5. Data Retention

- Web data stays in memory unless saved. Native genotype data, study results, customization and the most recent conversation and report can persist encrypted on the device (Section 2.2).
- Saved web data stays encrypted in your browser until you delete it or clear that browser's site data.
- Native sync records can remain in the platform cloud until deleted, and may be recreated by another syncing device. Provider backups, sync keys, service metadata and copies on other devices may remain according to platform policies. The app's Explorer backend is not the native vault-sync store.
- Search text and embeddings may be held in the embedding service's in-process cache. Hosting, infrastructure logs, backups and retention have not been independently verified.
- Exported files are outside the app's encrypted vault and must be managed and deleted separately.
- Web account and payment records are handled by Dynamic and Stripe; native purchases are handled by Apple or Google. These providers set their own retention periods. Blockchain transactions are permanent.
- Google Analytics retains data according to its settings and policies; different retention rules can apply to user-level data and aggregated reports. Advertising platforms retain data under their own policies. The production settings and provider retention periods have not been independently verified here.

---

## 6. Web Cookies and Tracking

The web app uses:
- Essential cookies and browser storage for app functionality and sign-in.
- Analytics cookies for usage statistics.
- Advertising pixels and cookies from Google, Reddit, and X to measure ad performance.

You may disable cookies or block trackers in your browser settings. Core features remain available, although sign-in and payments may require cookies.

---

## 7. Security

We use security measures that include:
- The production Explorer backend requires HTTPS. The configurable Ollama client uses an HTTP endpoint; remote Ollama requests may not be encrypted in transit.
- Genetic-file import and matching run locally. Saved web data is passphrase-encrypted; native vault data is protected with device-authenticated keys. Optional sync encrypts records before they are sent to the platform cloud.
- Provider and platform-cloud security depends on those providers' systems and terms; we do not claim a particular provider-side retention or execution guarantee.

However, no system is perfectly secure.
Third-party incidents and processing are also subject to those providers' practices and applicable terms.

---

## 8. Breach Notification and User Communication

We may not have contact details for every user. Account, payment and support providers may hold contact information, and available contact information can vary by platform.

In the event of a security incident that may affect user data, we intend to make reasonable efforts to provide notice as appropriate, including through available app or public channels and any individual notices required by law.

We encourage you to:
- Review this Privacy Policy periodically for updates
- Follow our official social media accounts for important announcements
- Check the application homepage for any security notices

---

## 9. Research Ethics

Monadic DNA Explorer does not perform independent research with user data.  
If future aggregated research use is proposed, we will implement **explicit opt-in consent** before participation.

---

## 10. International Processing

The Explorer backend and third-party providers described in Section 4 may process data in the United States or other countries. Processing locations and applicable safeguards depend on the service and its configuration.

---

## 11. Children’s Privacy

This Service is intended for individuals **18 years or older**.  
We do not knowingly process data from minors.

---

## 12. Policy Updates

We may update this policy periodically.  
All changes will be posted publicly with a new **Effective Date**.  
Notice of changes may be provided through available app or public channels, or directly where required by law. See the Terms for changes to those Terms.

---

## 13. Contact

**Recherché Inc.**  
Attn: Legal Department  
456 Johnson Ave, Unit 216
Brooklyn, NY 11237

Email: support@monadicdna.com

---

## 14. Acknowledgment

By using Monadic DNA Explorer, you acknowledge that:
- Importing a raw genotype file is processed locally, but AI features, study search, user attachments, and optional platform sync can send data off-device as described above.
- Native sync stores encrypted records with Apple or Google; provider backups and copies on other devices may persist after local deletion or sync is turned off.
- If you use the web app, it uses analytics and advertising measurement; native app code does not include those web analytics integrations.
- Paid features involve Apple, Google, Dynamic, Stripe, or public blockchain services, depending on platform and payment method.
- We do not independently verify AI, cloud, infrastructure, or payment-provider retention and security practices.
