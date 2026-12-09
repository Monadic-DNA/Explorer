# Monadic DNA Explorer - Terms and Conditions
**Effective Date:** December 2, 2026
**Version:** 2.1

---

## 1. Welcome to Monadic DNA Explorer

These Terms and Conditions (“Terms”) govern your use of the **Monadic DNA Explorer** web application and native iOS and Android apps (“Service,” “App,” or “Platform”), operated by **Recherché Inc.**, a Delaware corporation headquartered in New York City (“we,” “us,” or “our”).

By accessing or using the Service, you agree to be bound by these Terms. If you do not agree, please do not use the Service.

---

## 2. Purpose and Scope

Monadic DNA Explorer is a **genetic research and educational platform** designed to let users explore genetic variants in the context of published Genome-Wide Association Studies (GWAS).

Its **primary purpose** is to advance scientific understanding and research literacy, not to provide health or diagnostic advice.

---

## 3. Acceptance of Terms

By using the Service, you confirm that you:
- Have read, understood, and accepted these Terms and our Privacy Policy (incorporated by reference).
- Have the authority and legal capacity to enter into this agreement.

---

## 4. Description of Service

Through Monadic DNA Explorer, users can:
- Upload genotype data (e.g., from 23andMe or AncestryDNA).
- Explore published GWAS data curated by the **NHGRI-EBI GWAS Catalog**.
- Apply research filters and view quality scores for each study.
- Optionally use AI-based interpretation, chat, and reports, which send prompt content to the selected AI provider (Section 8.1). Native apps require AI-sharing confirmation first.
- Save data in an encrypted local vault in the native apps, or use the web app's save feature.
- Optionally enable native encrypted sync through iCloud or Google Drive, independently of direct AI-provider requests.
- Purchase subscriptions or report passes through the Apple App Store, Google Play, or supported web payment options.

Importing a genotype file is processed locally and does not upload the raw file. AI prompts, study-search text, optional cloud sync, and user-selected exports are separate data flows described in our Privacy Policy. AI providers and platform cloud services may process data you choose to send to them.

---

## 5. Research and Educational Use Only

This Service is for **research and educational use only**. You must not use it to:
- Diagnose, treat, or prevent any medical condition.
- Make health, lifestyle, or genetic decisions.
- Replace professional healthcare or counseling advice.

Results represent **population-level associations** and should not be interpreted as medical or deterministic findings.

---

## 6. Eligibility

You must be **18 years or older** to use this Service.  
If you upload data belonging to someone else, you confirm that you have legal authorization to do so.

---

## 7. User Data and Ownership

### 7.1 Processing
The genotype file you select is parsed and matched locally. AI features send matched results and relevant prompt content to the selected provider; native apps require AI-sharing confirmation first, while web AI features do not use the same confirmation control. Study retrieval can send questions, portions of native Chat text attachments, or generated search terms to the configured Explorer backend as a separate data flow. Optional native sync separately uploads encrypted vault records to Apple or Google services. See the Privacy Policy for the data categories, destinations, and limits of deletion.

In the web app, unsaved data is generally held in browser memory. Native apps persist data, including the most recent conversation and report, in an encrypted on-device vault until deleted.

### 7.2 Saving on Your Device
Web **Save** encrypts data with a passphrase and stores it in that browser. Native apps use device-authenticated key protection for their encrypted vaults; optional same-platform sync stores app-encrypted records in the user's private iCloud or Google Drive app-data area and uses a separate platform-managed sync key. Key backup and restoration depend on platform and device settings and are not guaranteed. The platform provider handles the account and cloud storage. You are responsible for your device, account security, and exported files. Deleting local data does not delete the cloud copy, copies on other devices, or user-managed exports. Turning off enabled sync requests deletion of live cloud records; sync-key removal is best-effort, provider backups and other copies may remain, and another syncing device may recreate cloud records.

You may export your results to a file on your device. Results exports are not encrypted by the app; device or storage-provider protections may still apply. Portable vault exports are a separate option and are encrypted by the app. For unencrypted results exports, we recommend that you:
- Store exported files securely on encrypted storage
- Delete exported files when no longer needed
- Never upload exported files to cloud services or unsecured locations

### 7.3 Ownership
You retain full ownership of your uploaded data.  
By using the Service, you grant Recherché Inc. a **temporary, limited license** to process that data solely for the purpose of providing the Service.

### 7.4 Accounts and Paid Features
The native apps do not require a Monadic DNA account. Native purchases are tied to the Apple App Store or Google Play account; those providers process payment details and return purchase/entitlement information to the app. Web sign-in and payment options may use Dynamic, Stripe, and supported public blockchains. Blockchain transactions are permanent and publicly visible. Optional iCloud/Google sync uses platform accounts, not a Monadic DNA account.

If you enable iCloud sync on iOS, the app includes a report-pass ledger in its encrypted sync records. See the [Privacy Policy](privacy_policy.md#24-account-and-payment-data) for details on the records that sync.

We may not have contact details for every user; available contact information can vary by platform and provider.

### 7.5 Payments, Renewals, and Refunds
You see the applicable price and currency before you pay. Prices may change. Price changes do not affect a period you have already paid for.

- **Web card subscriptions** are billed monthly through Stripe and renew automatically until you cancel through the web subscription controls. Cancellation takes effect at the end of the current billing period, and you keep access until then.
- **Native subscriptions and report passes** are billed and managed by the Apple App Store or Google Play. Use the store account's subscription controls to cancel; renewals, refunds, and billing terms are subject to that store's rules. Report passes grant one generation of the report type purchased.
- **Stablecoin subscriptions** are prepaid and do not renew automatically. Each payment adds access time in proportion to its U.S. dollar value at the monthly price. You must send payments from the wallet you sign in with, to the payment address shown in the app, on a supported network and in a supported token. Payments sent to the wrong address or network, or in an unsupported token, may be unrecoverable, and we are not responsible for them. Blockchain network fees are your responsibility.
- **One-time reports** grant one generation of the report type you purchased. The timing of pass use differs by platform. Native apps can save the most recent report in the encrypted device vault; save, print, or download reports you wish to keep separately. AI-provider retention is governed by the provider's practices.

Apple and Google handle refund requests for purchases made through their respective stores under their store rules and applicable law. Web payments are non-refundable, including for partial subscription periods, except where required by law. If a paid web report fails to generate because of an error on our side, or you believe you were charged in error for a web purchase, contact us at support@monadicdna.com and we will review your request.

Promotional discounts, such as the discount for connecting your X account, apply once per account unless stated otherwise and cannot be exchanged for cash.

In the event of a security incident, policy change, or other material update, we intend to make reasonable efforts to provide notice as appropriate, including through available app or public channels and any individual notices required by law.

You are encouraged to periodically check the application and our official channels for important announcements.

---

## 8. Third-Party Services

### 8.1 AI Providers
AI requests can include matched SNP identifiers, genotypes and risk information; your questions and conversation history; relevant profile details; optional Health summaries; and text or images you attach. Native apps require AI-sharing confirmation before these requests; changing provider, model, credentials, backend, Ollama destination, or Health sharing clears that confirmation and cancels pending work where possible. Web AI features do not use the same native confirmation control. Revocation cannot recall information already sent.

- **nilAI (default):** The app sends AI prompts directly to nilAI. If you use nilAI access provided by Explorer, the app separately requests an access token from the Explorer backend. The token request does not include the AI prompt. We do not make a guarantee here about provider-side retention, deletion, or protected execution; consult nilAI's current terms and privacy materials.
- **Ollama:** Requests go to the server address you configure. A remote server operator may access request contents. The current native client constructs an HTTP endpoint, so remote use may expose contents in transit on an untrusted network.
- **Hugging Face:** Requests are sent using your configured API key and model identifier. Hugging Face's current terms and privacy practices apply; routing and downstream processing may vary.

Study retrieval is separate from AI inference and can send question text, portions of native Chat text attachments, or generated terms to the configured Explorer backend. Its search service can cache normalized query text in process memory, and some study-search parameters can appear in backend logs; infrastructure logging and retention have not been independently verified. Do not send information unless you accept those destinations and their current practices.

### 8.2 GWAS Catalog
We use publicly available GWAS data from the **NHGRI-EBI GWAS Catalog**.  
We do not guarantee the accuracy or completeness of third-party research data.

### 8.3 Web Analytics and Advertising
The web app uses **Google Analytics** to understand how users interact with it, and advertising measurement tools from **Google Ads**, **Reddit**, and **X** to understand which ads bring people to the web app. These tools can receive usage events and identifiers such as IP address and, for some events, browser user agent. See our Privacy Policy for details.
- You can limit tracking via browser settings, a content blocker, or Google’s Analytics Opt-Out extension.
- Events can reveal use of DNA-related features and include counts; error events may include truncated error messages. App event payloads are not intended to include genotype values, individual matched variants, report contents or personalization details.

### 8.4 Sign-in, Payment, Sync, and Referral Providers
Web sign-in is provided by **Dynamic**, web card payments by **Stripe**, and stablecoin payment checks by **Alchemy**. Native purchases use the Apple App Store or Google Play, and native sync uses iCloud/CloudKit or Google Drive and Play services Block Store. If you connect your X account for a web discount, purchase information is shared with **ReplyCorp** to reward referrals. Provider terms also apply.

---

## 9. Permitted and Prohibited Use

You agree to use the Service only for lawful, research-related purposes. You must not:
- Use the Service for medical or clinical applications.
- Upload data you do not have rights to.
- Reverse engineer, automate, or exploit the platform.
- Redistribute Service content for commercial purposes.
- Misrepresent your identity or affiliation.

---

## 10. Intellectual Property

- The Monadic DNA Explorer software, design, and content are owned by **Recherché Inc.**
- “Monadic DNA Explorer” and associated marks are trademarks of Recherché Inc.
- You retain ownership of your data; generated results are licensed for personal and research use only.

---

## 11. Disclaimers

THE SERVICE IS PROVIDED “AS IS” AND “AS AVAILABLE.”  
We disclaim all warranties of accuracy, reliability, or fitness for a particular purpose.

We make no warranties regarding:
- Third-party systems (e.g., AI providers, Dynamic, Stripe, Google, Reddit, X).
- Uninterrupted or error-free service operation.
- Scientific validity of GWAS study data.

---

## 12. Limitation of Liability

To the fullest extent permitted by law:
- Recherché Inc. shall not be liable for indirect, incidental, or consequential damages.
- Total liability shall not exceed the greater of **$100** or any fees paid in the past 12 months.
- Recherché Inc. is **not liable** for security breaches, data handling, or retention by third-party services (including AI providers, sign-in and payment providers, and analytics and advertising providers).
- Recherché Inc. is **not liable** for loss of data saved on your device, including loss caused by a forgotten passphrase, cleared browser data, or access by someone using your device.

---

## 13. Indemnification

You agree to indemnify and hold harmless Recherché Inc. from any claims, damages, or losses arising from:
- Your use or misuse of the Service.
- Your uploaded data.
- Any reliance on the Service’s research results.

---

## 14. Privacy and Data Security

Your privacy is governed by our **Privacy Policy**, which explains:
- How we process and protect uploaded genetic data, including data you save on your device.
- How we handle account and payment data for paid features.
- How we use analytics and advertising measurement, and your controls over them.

---

## 15. Modifications

We may update these Terms periodically. Notice may be provided through available app or public channels, or directly where required by law. The latest version will be available on our public website and GitHub repository.

---

## 16. Termination

We may suspend or discontinue access at any time.  
Closing a web browser tab removes unsaved web data from that tab. Native app data remains in its encrypted vault until you delete it; optional synced records and exports are separate copies and must be managed separately.

---

## 17. Governing Law

These Terms are governed by the laws of **New York State**, without regard to conflict of law principles.  
Disputes not subject to arbitration shall be resolved in the courts of **New York County, NY**.

---

## 18. Contact

**Recherché Inc.**  
Attn: Legal Department  
456 Johnson Ave, Unit 216
Brooklyn, NY 11237

Email: support@monadicdna.com

---

## 19. Acknowledgment

By using Monadic DNA Explorer, you acknowledge that:
- You understand it is a **research and educational tool**, not a medical product.
- Importing a raw genotype file is processed locally, but AI features, study search, attachments, and optional platform sync may send data off-device as described in the Privacy Policy.
- Native apps store data in an encrypted local vault; optional sync stores encrypted records in platform cloud services, and deletion of one copy does not delete copies on other devices or provider backups.
- You are responsible for your device, platform accounts, web passphrase, and exported files; native sync-key recovery depends on the platform.
- We do **not** independently verify third-party AI, cloud, billing, or infrastructure retention and security practices.
- You agree to review these Terms periodically for updates.
