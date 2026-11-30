# Tripsy

Log every trip payment on the spot, split it with exactly the people it was for, and settle up with one-tap UPI links.

Android native · Kotlin + Jetpack Compose · Firebase (free Spark plan). Full roadmap: [FEATURES.md](FEATURES.md).

## What it does
- Google sign-in
- Create a trip; invite friends by QR code, 6-letter code or `tripsy://join/CODE` link
- Add an expense in seconds: number pad, quick labels (🍛 Food, ⛽ Fuel…), who paid, and face chips for who it was for (everyone by default, tap to remove)
- Live feed for the whole group; tap an expense to edit or delete it
- Trip total, your share, and whether you owe or get back
- Settle up: fewest transfers, "Pay with UPI" opens GPay/PhonePe with the amount filled in
- Payments count once the receiver taps "Got it"
- Works offline: expenses save to the phone and sync when there's signal
- **Smarter splitting:** "I'm away" leaves you out of new splits; the add screen offers "Everyone here" and "Same as last time"; **Later** on a payment prompt saves it to a "Needs splitting" list that stays out of balances until someone picks who it was for
- **Uneven splits:** split an expense **Equally**, **By shares** (give whoever had double 2×) or by **Exact amounts** (with "Split the rest equally" for the leftover). Paying for someone else is just picking them alone in the split. Expenses with exact amounts change through Edit rather than "Add me" / "Not me", so the amounts always add up
- **Fair play:** everyone confirms their own share ("✓ Mine" / "Not me", silence counts as yes after 6 hours), can add or remove themselves, and every edit or deletion is shown in the feed. Saving the same amount twice within 30 minutes asks "Already added?". The trip creator can lock the trip so the numbers can't change during settle-up.
- **Money tools** (Insights tab): who should pay next, a per-person budget meter, spending by category and per person, and export to a spreadsheet (CSV)
- **Live map & safety** (📍 in the trip's top bar): opt-in location sharing with a visible notification, everyone's pin with last seen and battery, a "Regroup here" pin, alerts when someone is 2 km+ from the group, and an 🆘 SOS button that alerts everyone who's sharing
- **Plan tab:** group polls, a day-by-day itinerary with rough costs, a shared packing list ("I'll bring it"), and a booking vault for PNRs and confirmation numbers. On the map, one-tap convoy signals (⛽ Fuel stop, ✋ Wait for me…) alert everyone who's sharing
- **Social & memories:** react to and comment on expenses, an opt-in 9 PM recap of the day, and 🎁 Trip Wrapped (who funded the trip, priciest moment, busiest day, a personality for everyone) shareable as a story image
- **Auto-add UPI payments** (Android): switch it on for a trip, pay with GPay / PhonePe / Paytm or get a bank debit SMS, and Tripsy asks "₹300 to Sharma Dhaba · Add to Goa Trip?" with **Everyone / Pick people / Later** (swipe away to skip). Needs notification access; only payment alerts are read, only while auto-add is on, and nothing is saved until you tap.

## One-time Firebase setup (free, ~10 minutes)
1. Go to <https://console.firebase.google.com> → **Add project** (Analytics not needed).
2. **Add app → Android**. Package name: `com.tripsy.app`.
3. Add your debug SHA-1 (needed for Google sign-in):
   ```bash
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android | grep SHA1
   ```
   If `~/.android/debug.keystore` doesn't exist yet, build the app once first.
4. **Authentication → Get started → Sign-in method → Google → Enable**.
5. **Firestore Database → Create database** (production mode, a region near you, e.g. `asia-south1`).
6. **Firestore → Rules**: paste the contents of [firestore.rules](firestore.rules) → Publish.
7. **Project settings → Your apps → download `google-services.json`** and put it in `app/`.
   Do this *after* step 4, so it contains the Google sign-in client ID.

## Build and run
Open the folder in Android Studio and press Run, or:
```bash
./gradlew :app:installDebug
```
Unit tests (split maths including uneven splits, settle-up, money formatting, UPI links, join codes):
```bash
./gradlew :app:testDebugUnitTest
```
Without `google-services.json` the app still builds, and shows a setup screen at launch.

## Known limits
- `tripsy://` links aren't clickable in WhatsApp; friends use the QR or code. Real https invite links come with Firebase Hosting later.
- Creating or joining a trip needs internet; adding expenses doesn't.
- Some UPI apps limit amounts on payment links to personal UPI IDs. "Copy UPI ID" is the fallback.
- SOS and convoy alerts reach people whose location sharing is on (their phone is already listening); others see the SOS banner when they open the trip. Map tiles © OpenStreetMap contributors.
- Auto-add recognises common UPI app and bank SMS wording; unusual formats may be missed (add those manually). iPhone can't read notifications, so it's Android-only.
