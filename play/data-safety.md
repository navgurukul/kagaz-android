# Play Console: Data safety answers

**Does your app collect or share any of the required user data types?** Yes

**Is all of the user data collected by your app encrypted in transit?** Yes (Firebase uses HTTPS)

**Do you provide a way for users to request that their data is deleted?** No account data exists. Analytics is pseudonymous; users can switch it off in Settings. Answer: "No" (not applicable).

## Data types collected

| Category | Type | Collected | Shared | Processed ephemerally | Required/optional | Purpose |
|---|---|---|---|---|---|---|
| App activity | App interactions | Yes | No | No | Optional (user can turn off) | Analytics |
| App info and performance | Diagnostics | Yes | No | No | Optional | Analytics |
| Device or other IDs | Device or other IDs (Firebase app-instance ID) | Yes | No | No | Optional | Analytics |

Not collected: location (precise), personal info (name, email, etc.), financial info, health, messages, photos/videos, audio, files and docs, calendar, contacts, web browsing.

Note on files and photos: documents and camera images are processed **on the device only** and never transmitted, so they are not "collected" under Play's definition.

Note on feedback: "Send feedback" hands a prefilled message to the user's own email app, which sends it only when the
user taps Send. Kagaz itself transmits nothing, so this is not "collected" by the app (same as sharing a PDF).

## Other declarations
- **Ads:** No, the app does not contain ads
- **App access:** All functionality is available without special access (no login)
- **Content rating:** Utility / productivity, no user-generated content shared, no violence etc. Expected: Everyone / 3+
- **Target audience:** 13+ (do not select under-13 age groups, to avoid Families policy requirements with Firebase Analytics)
- **News app:** No
- **Government app:** No
- **Financial features:** None (UPI QR generator only encodes a payment link; the app doesn't process payments)
- **Health:** No
- **Category:** Productivity
- **Contact email:** hi@navgurukul.org
- **Website:** https://www.navgurukul.org
